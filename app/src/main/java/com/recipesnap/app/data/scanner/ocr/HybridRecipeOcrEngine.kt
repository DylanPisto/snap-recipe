package com.recipesnap.app.data.scanner.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

data class HybridOcrResult(
    val text: String,
    val lineCount: Int,
    val averageConfidence: Float,
    val usedPaddleOcr: Boolean,
    val usedTrOcr: Boolean,
)

/**
 * Two-stage offline hybrid OCR pipeline:
 * 1. Baked-in PaddleOCR v5 Mobile (Det + Rec) with ML Kit line-box fallback so faint ink,
 *    angled/varied photos, and two-column layouts are cleanly segmented into reading order.
 * 2. Optional TrOCR Small Handwritten pack automatically kicks in for low-confidence lines
 *    (or all lines when Handwriting Boost is active) for cursive and messy handwritten notes.
 */
class HybridRecipeOcrEngine(
    context: Context,
    val handwritingPackManager: HandwritingPackManager,
) {
    private val paddleEngine = PaddleOcrEngine(context)
    private val trOcrEngine = TrOcrHandwritingEngine(handwritingPackManager)

    fun isPaddleOcrAvailable(): Boolean = paddleEngine.isAvailable()
    fun isHandwritingPackReady(): Boolean = trOcrEngine.isReady()

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        preferHandwriting: Boolean = false,
    ): HybridOcrResult {
        val mlKitLines = runMlKitLineDetection(bitmap)
        val paddleBoxes = if (paddleEngine.isAvailable()) {
            paddleEngine.detectBoxes(bitmap)
        } else {
            emptyList()
        }

        // If raw photo yielded very few detections (e.g. faint pencil / shadowed notebook),
        // also try a contrast-enhanced pass for detection.
        val detBoxes = if (paddleBoxes.size + mlKitLines.size < 3) {
            val enhanced = createHandwritingEnhancedBitmap(bitmap)
            try {
                val enhancedPaddle = if (paddleEngine.isAvailable()) {
                    paddleEngine.detectBoxes(enhanced)
                } else {
                    emptyList()
                }
                val enhancedMlKit = runMlKitLineDetection(enhanced)
                val baseMerged = OcrPostProcessor.mergeBoxes(paddleBoxes, mlKitLines.map { it.box })
                val enhancedMerged = OcrPostProcessor.mergeBoxes(
                    enhancedPaddle,
                    enhancedMlKit.map { it.box },
                )
                OcrPostProcessor.mergeBoxes(baseMerged, enhancedMerged)
            } finally {
                enhanced.recycle()
            }
        } else {
            OcrPostProcessor.mergeBoxes(paddleBoxes, mlKitLines.map { it.box })
        }

        if (detBoxes.isEmpty()) {
            val mlFallbackText = mlKitLines.joinToString("\n") { it.text }.trim()
            return HybridOcrResult(
                text = mlFallbackText,
                lineCount = mlKitLines.size,
                averageConfidence = if (mlFallbackText.isNotEmpty()) 0.55f else 0f,
                usedPaddleOcr = false,
                usedTrOcr = false,
            )
        }

        val orderedRows = OcrPostProcessor.orderBoxesReadingOrder(detBoxes, bitmap.width)
        val trOcrReady = trOcrEngine.isReady()
        val paddleReady = paddleEngine.isAvailable()

        var usedPaddle = false
        var usedTrOcr = false
        var trOcrLinesProcessed = 0
        var confSum = 0.0
        var recognizedCount = 0

        val recognizedRows = orderedRows.map { row ->
            row.mapNotNull { box ->
                val crop = paddleEngine.cropBox(bitmap, box) ?: return@mapNotNull null
                try {
                    val paddleRes = if (paddleReady) {
                        usedPaddle = true
                        paddleEngine.recognizeLine(crop)
                    } else {
                        OcrDecodeResult("", 0f)
                    }

                    val shouldRunTrOcr = trOcrReady &&
                        trOcrLinesProcessed < MAX_TROCR_LINES_PER_PAGE &&
                        (preferHandwriting || paddleRes.confidence < TROCR_CONFIDENCE_THRESHOLD || paddleRes.text.length < 2)

                    val finalLine = if (shouldRunTrOcr) {
                        trOcrLinesProcessed++
                        val trText = trOcrEngine.recognizeLine(crop).trim()
                        if (trText.isNotEmpty()) {
                            usedTrOcr = true
                            val chosen = chooseBetterLine(
                                paddleText = paddleRes.text,
                                paddleConfidence = paddleRes.confidence,
                                trOcrText = trText,
                                preferHandwriting = preferHandwriting,
                            )
                            if (chosen == trText) {
                                OcrLine(
                                    box = box,
                                    text = trText,
                                    confidence = maxOf(paddleRes.confidence, 0.88f),
                                    engine = OcrLine.ENGINE_TROCR,
                                )
                            } else {
                                OcrLine(
                                    box = box,
                                    text = paddleRes.text,
                                    confidence = paddleRes.confidence,
                                    engine = OcrLine.ENGINE_PADDLE,
                                )
                            }
                        } else if (paddleRes.text.isNotEmpty()) {
                            OcrLine(box, paddleRes.text, paddleRes.confidence, OcrLine.ENGINE_PADDLE)
                        } else {
                            null
                        }
                    } else if (paddleRes.text.isNotEmpty()) {
                        OcrLine(box, paddleRes.text, paddleRes.confidence, OcrLine.ENGINE_PADDLE)
                    } else {
                        findMatchingMlKitLine(box, mlKitLines)
                    }

                    if (finalLine != null && finalLine.text.isNotBlank()) {
                        confSum += finalLine.confidence
                        recognizedCount++
                        finalLine
                    } else {
                        null
                    }
                } finally {
                    crop.recycle()
                }
            }
        }

        val assembled = OcrPostProcessor.assembleLines(recognizedRows)
        if (assembled.isBlank() && mlKitLines.isNotEmpty()) {
            val fallback = mlKitLines.joinToString("\n") { it.text }.trim()
            return HybridOcrResult(
                text = fallback,
                lineCount = mlKitLines.size,
                averageConfidence = 0.55f,
                usedPaddleOcr = usedPaddle,
                usedTrOcr = usedTrOcr,
            )
        }

        val avgConf = if (recognizedCount > 0) (confSum / recognizedCount).toFloat() else 0f
        return HybridOcrResult(
            text = assembled,
            lineCount = recognizedCount,
            averageConfidence = avgConf,
            usedPaddleOcr = usedPaddle,
            usedTrOcr = usedTrOcr,
        )
    }

    private fun chooseBetterLine(
        paddleText: String,
        paddleConfidence: Float,
        trOcrText: String,
        preferHandwriting: Boolean,
    ): String {
        if (paddleText.isBlank()) return trOcrText
        if (trOcrText.isBlank()) return paddleText
        if (preferHandwriting) {
            // In Handwriting Boost mode, trust TrOCR unless PaddleOCR was near-certain printed text
            // and TrOCR returned something suspiciously tiny.
            if (paddleConfidence >= 0.96f && trOcrText.length * 2 < paddleText.length) {
                return paddleText
            }
            return trOcrText
        }
        // In auto hybrid mode, prefer TrOCR when PaddleOCR confidence was weak
        return if (paddleConfidence < TROCR_CONFIDENCE_THRESHOLD) trOcrText else paddleText
    }

    private fun findMatchingMlKitLine(box: OcrBox, mlKitLines: List<OcrLine>): OcrLine? {
        return mlKitLines.firstOrNull { ml ->
            val cx = ml.box.centerX
            val cy = ml.box.centerY
            cx >= box.left && cx <= box.right && cy >= box.top && cy <= box.bottom
        }
    }

    private suspend fun runMlKitLineDetection(bitmap: Bitmap): List<OcrLine> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val visionText = recognizer.process(InputImage.fromBitmap(bitmap, 0)).awaitResult()
            visionText.textBlocks
                .flatMap { it.lines }
                .mapNotNull { line ->
                    val rect = line.boundingBox ?: return@mapNotNull null
                    val txt = line.text.trim()
                    if (txt.isEmpty()) return@mapNotNull null
                    val conf = line.confidence.takeIf { it > 0f } ?: 0.7f
                    val box = OcrBox(
                        left = rect.left.coerceIn(0, bitmap.width),
                        top = rect.top.coerceIn(0, bitmap.height),
                        right = rect.right.coerceIn(0, bitmap.width),
                        bottom = rect.bottom.coerceIn(0, bitmap.height),
                        score = conf,
                    )
                    if (box.width < 6 || box.height < 6) return@mapNotNull null
                    OcrLine(
                        box = box,
                        text = txt,
                        confidence = conf,
                        engine = OcrLine.ENGINE_MLKIT,
                    )
                }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private fun createHandwritingEnhancedBitmap(source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val grayscale = ColorMatrix().apply {
            setSaturation(0f)
        }
        val contrast = 1.65f
        val translate = ((-0.5f * contrast + 0.5f) * 255f) + 14f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        grayscale.postConcat(contrastMatrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayscale)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    fun close() {
        paddleEngine.close()
        trOcrEngine.close()
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWithException(err)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }

    companion object {
        private const val TROCR_CONFIDENCE_THRESHOLD = 0.86f
        private const val MAX_TROCR_LINES_PER_PAGE = 55
    }
}
