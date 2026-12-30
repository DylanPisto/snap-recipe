package com.recipesnap.app.data.scanner.ocr

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class OcrBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val score: Float = 1f,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val area: Int get() = width * height
}

data class OcrLine(
    val box: OcrBox,
    val text: String,
    val confidence: Float,
    val engine: String = ENGINE_PADDLE,
) {
    companion object {
        const val ENGINE_PADDLE = "paddle"
        const val ENGINE_TROCR = "trocr"
        const val ENGINE_MLKIT = "mlkit"
    }
}

data class OcrDecodeResult(
    val text: String,
    val confidence: Float,
)

/**
 * Pure-Kotlin post-processing for PP-OCRv5 detection probability maps, CTC decoding,
 * multi-detector box merging, and layout-aware (including two-column) reading-order sorting.
 */
object OcrPostProcessor {

    fun extractTextBoxes(
        probMap: FloatArray,
        mapWidth: Int,
        mapHeight: Int,
        origWidth: Int,
        origHeight: Int,
        binaryThreshold: Float = 0.30f,
        boxThreshold: Float = 0.50f,
        unclipRatio: Float = 1.50f,
        minComponentPixels: Int = 10,
        maxCandidates: Int = 400,
    ): List<OcrBox> {
        if (mapWidth <= 0 || mapHeight <= 0 || origWidth <= 0 || origHeight <= 0) return emptyList()
        val total = mapWidth * mapHeight
        if (probMap.size < total) return emptyList()

        val visited = ByteArray(total)
        val queue = IntArray(total)
        val boxes = mutableListOf<OcrBox>()

        val scaleX = origWidth.toFloat() / mapWidth.toFloat()
        val scaleY = origHeight.toFloat() / mapHeight.toFloat()

        for (y in 0 until mapHeight) {
            val rowOffset = y * mapWidth
            for (x in 0 until mapWidth) {
                val startIdx = rowOffset + x
                if (visited[startIdx].toInt() != 0 || probMap[startIdx] <= binaryThreshold) continue

                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = 1

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var count = 0
                var scoreSum = 0.0

                while (head < tail) {
                    val idx = queue[head++]
                    val cx = idx % mapWidth
                    val cy = idx / mapWidth
                    count++
                    scoreSum += probMap[idx]
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    if (cx > 0) {
                        val n = idx - 1
                        if (visited[n].toInt() == 0 && probMap[n] > binaryThreshold) {
                            visited[n] = 1
                            queue[tail++] = n
                        }
                    }
                    if (cx + 1 < mapWidth) {
                        val n = idx + 1
                        if (visited[n].toInt() == 0 && probMap[n] > binaryThreshold) {
                            visited[n] = 1
                            queue[tail++] = n
                        }
                    }
                    if (cy > 0) {
                        val n = idx - mapWidth
                        if (visited[n].toInt() == 0 && probMap[n] > binaryThreshold) {
                            visited[n] = 1
                            queue[tail++] = n
                        }
                    }
                    if (cy + 1 < mapHeight) {
                        val n = idx + mapWidth
                        if (visited[n].toInt() == 0 && probMap[n] > binaryThreshold) {
                            visited[n] = 1
                            queue[tail++] = n
                        }
                    }
                }

                if (count < minComponentPixels) continue
                val meanScore = (scoreSum / count).toFloat()
                if (meanScore < boxThreshold) continue

                val bw = (maxX - minX + 1).toFloat()
                val bh = (maxY - minY + 1).toFloat()
                val perimeter = 2f * (bw + bh)
                val expand = if (perimeter > 0f) (bw * bh * unclipRatio) / perimeter else 0f

                val left = ((minX - expand) * scaleX).roundToInt().coerceIn(0, origWidth)
                val top = ((minY - expand) * scaleY).roundToInt().coerceIn(0, origHeight)
                val right = ((maxX + 1 + expand) * scaleX).roundToInt().coerceIn(0, origWidth)
                val bottom = ((maxY + 1 + expand) * scaleY).roundToInt().coerceIn(0, origHeight)

                if (right - left >= 8 && bottom - top >= 8) {
                    boxes.add(OcrBox(left, top, right, bottom, meanScore))
                }
            }
        }

        return boxes
            .sortedByDescending { it.score }
            .take(maxCandidates)
    }

    /**
     * Merges a primary detector's boxes with secondary boxes (e.g. ML Kit line boxes) so faint
     * cursive or low-contrast lines missed by one detector are still recovered without duplicating
     * already-detected lines.
     */
    fun mergeBoxes(
        primary: List<OcrBox>,
        secondary: List<OcrBox>,
        overlapThreshold: Float = 0.35f,
    ): List<OcrBox> {
        if (secondary.isEmpty()) return primary
        if (primary.isEmpty()) return secondary
        val merged = primary.toMutableList()
        for (candidate in secondary) {
            val covered = merged.any { existing ->
                overlapRatio(candidate, existing) >= overlapThreshold
            }
            if (!covered) {
                merged.add(candidate)
            }
        }
        return merged
    }

    private fun overlapRatio(a: OcrBox, b: OcrBox): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interW = (interRight - interLeft).coerceAtLeast(0)
        val interH = (interBottom - interTop).coerceAtLeast(0)
        val interArea = interW * interH
        if (interArea <= 0) return 0f
        val minArea = min(a.area, b.area).coerceAtLeast(1)
        return interArea.toFloat() / minArea.toFloat()
    }

    /**
     * Orders detected boxes into reading-order visual lines.
     * Automatically detects two-column recipe cards/cookbook pages (with optional full-width title
     * headers above the columns) so left-column ingredients and right-column steps stay intact
     * instead of getting interleaved across columns.
     */
    fun orderBoxesReadingOrder(
        boxes: List<OcrBox>,
        pageWidth: Int,
    ): List<List<OcrBox>> {
        if (boxes.isEmpty()) return emptyList()
        if (boxes.size < 6 || pageWidth <= 0) {
            return clusterIntoVisualLines(boxes)
        }

        val gutterX = findTwoColumnGutter(boxes, pageWidth)
            ?: return clusterIntoVisualLines(boxes)

        val spanningTop = mutableListOf<OcrBox>()
        val leftCol = mutableListOf<OcrBox>()
        val rightCol = mutableListOf<OcrBox>()
        val spanningBottom = mutableListOf<OcrBox>()

        val colBoxes = boxes.filter { it.right <= gutterX || it.left >= gutterX }
        val minColTop = colBoxes.minOfOrNull { it.top } ?: 0

        for (box in boxes) {
            val spansGutter = box.left < gutterX && box.right > gutterX
            when {
                spansGutter && box.centerY <= minColTop + box.height -> spanningTop.add(box)
                spansGutter -> spanningBottom.add(box)
                box.centerX < gutterX -> leftCol.add(box)
                else -> rightCol.add(box)
            }
        }

        if (leftCol.size < 2 || rightCol.size < 2) {
            return clusterIntoVisualLines(boxes)
        }

        return buildList {
            addAll(clusterIntoVisualLines(spanningTop))
            addAll(clusterIntoVisualLines(leftCol))
            addAll(clusterIntoVisualLines(rightCol))
            addAll(clusterIntoVisualLines(spanningBottom))
        }
    }

    private fun findTwoColumnGutter(boxes: List<OcrBox>, pageWidth: Int): Int? {
        val searchStart = (pageWidth * 0.28f).roundToInt()
        val searchEnd = (pageWidth * 0.72f).roundToInt()
        val step = max(8, pageWidth / 60)

        var bestGutter: Int? = null
        var bestScore = Int.MIN_VALUE

        var x = searchStart
        while (x <= searchEnd) {
            var leftCount = 0
            var rightCount = 0
            var crossingCount = 0
            var minLeftRightGap = Int.MAX_VALUE

            for (box in boxes) {
                when {
                    box.right <= x -> {
                        leftCount++
                        val gap = x - box.right
                        if (gap < minLeftRightGap) minLeftRightGap = gap
                    }
                    box.left >= x -> {
                        rightCount++
                        val gap = box.left - x
                        if (gap < minLeftRightGap) minLeftRightGap = gap
                    }
                    else -> {
                        // Allow 1-2 wide title/header lines at the very top of the page
                        crossingCount++
                    }
                }
            }

            val enoughPerColumn = leftCount >= 3 && rightCount >= 3
            val fewCrossers = crossingCount <= 2 && crossingCount.toFloat() / boxes.size <= 0.18f
            if (enoughPerColumn && fewCrossers) {
                val leftTop = boxes.filter { it.right <= x }.minOf { it.top }
                val leftBottom = boxes.filter { it.right <= x }.maxOf { it.bottom }
                val rightTop = boxes.filter { it.left >= x }.minOf { it.top }
                val rightBottom = boxes.filter { it.left >= x }.maxOf { it.bottom }
                val verticalOverlap = min(leftBottom, rightBottom) - max(leftTop, rightTop)
                if (verticalOverlap > 0) {
                    val balance = min(leftCount, rightCount) * 10 - crossingCount * 25
                    val gapBonus = minLeftRightGap.coerceAtMost(40)
                    val score = balance + gapBonus
                    if (score > bestScore) {
                        bestScore = score
                        bestGutter = x
                    }
                }
            }
            x += step
        }

        return bestGutter
    }

    private fun clusterIntoVisualLines(boxes: List<OcrBox>): List<List<OcrBox>> {
        if (boxes.isEmpty()) return emptyList()
        val sorted = boxes.sortedWith(compareBy<OcrBox> { it.top }.thenBy { it.left })
        val lines = mutableListOf<MutableList<OcrBox>>()

        for (box in sorted) {
            var placed = false
            for (line in lines) {
                val ref = line.last()
                val overlap = min(ref.bottom, box.bottom) - max(ref.top, box.top)
                val minHeight = min(ref.height, box.height).coerceAtLeast(1)
                if (overlap.toFloat() / minHeight.toFloat() >= 0.45f) {
                    line.add(box)
                    placed = true
                    break
                }
            }
            if (!placed) {
                lines.add(mutableListOf(box))
            }
        }

        return lines
            .sortedBy { line -> line.minOf { it.top } }
            .map { line -> line.sortedBy { it.left } }
    }

    /**
     * Greedy CTC decoder for PP-OCRv5 recognition outputs `[T, numClasses]`.
     * Index 0 is the CTC blank token.
     */
    fun decodeCtc(
        scores: FloatArray,
        timeSteps: Int,
        numClasses: Int,
        vocab: List<String>,
    ): OcrDecodeResult {
        if (timeSteps <= 0 || numClasses <= 0 || scores.size < timeSteps * numClasses) {
            return OcrDecodeResult("", 0f)
        }

        val sb = StringBuilder()
        var prevIdx = -1
        var confSum = 0.0
        var charCount = 0

        for (t in 0 until timeSteps) {
            val offset = t * numClasses
            var bestIdx = 0
            var bestVal = scores[offset]
            var minVal = bestVal
            for (c in 1 until numClasses) {
                val v = scores[offset + c]
                if (v > bestVal) {
                    bestVal = v
                    bestIdx = c
                }
                if (v < minVal) minVal = v
            }

            if (bestIdx != 0 && bestIdx != prevIdx) {
                if (bestIdx < vocab.size) {
                    sb.append(vocab[bestIdx])
                    val prob = if (minVal >= -0.01f && bestVal <= 1.01f) {
                        bestVal.coerceIn(0f, 1f)
                    } else {
                        // Compute softmax probability for bestIdx if raw logits were returned
                        var sumExp = 0.0
                        for (c in 0 until numClasses) {
                            sumExp += exp((scores[offset + c] - bestVal).toDouble())
                        }
                        if (sumExp > 0.0) (1.0 / sumExp).toFloat() else 0f
                    }
                    confSum += prob
                    charCount++
                }
            }
            prevIdx = bestIdx
        }

        val text = sb.toString().trim()
        val avgConf = if (charCount > 0) (confSum / charCount).toFloat() else 0f
        return OcrDecodeResult(text = text, confidence = avgConf)
    }

    /**
     * Formats recognized lines into clean newline-separated text while preserving same-line
     * horizontal tokens joined with a single space.
     */
    fun assembleLines(visualLines: List<List<OcrLine>>): String {
        return visualLines.mapNotNull { row ->
            val joined = row
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            joined.takeIf { it.isNotEmpty() }
        }.joinToString("\n")
    }
}
