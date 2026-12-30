package com.recipesnap.app.data.scanner.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrPipelineTest {

    @Test
    fun extractTextBoxes_findsSeparatedBlobsAndScalesToOriginalSize() {
        val mapW = 64
        val mapH = 64
        val prob = FloatArray(mapW * mapH)

        // Blob 1: rows 8..13, cols 6..30
        for (y in 8..13) {
            for (x in 6..30) {
                prob[y * mapW + x] = 0.85f
            }
        }
        // Blob 2: rows 36..41, cols 10..42
        for (y in 36..41) {
            for (x in 10..42) {
                prob[y * mapW + x] = 0.90f
            }
        }

        val boxes = OcrPostProcessor.extractTextBoxes(
            probMap = prob,
            mapWidth = mapW,
            mapHeight = mapH,
            origWidth = 640,
            origHeight = 640,
        )

        assertEquals(2, boxes.size)
        val sorted = boxes.sortedBy { it.top }
        assertTrue(sorted[0].top < 100 && sorted[0].bottom > 130)
        assertTrue(sorted[1].top in 300..370 && sorted[1].right > 410)
    }

    @Test
    fun decodeCtc_collapsesRepeatsAndSkipsBlanks() {
        // Vocab: 0=blank, 1="2", 2="5", 3="0", 4="g", 5=" "
        val vocab = listOf("", "2", "5", "0", "g", " ")
        val numClasses = vocab.size
        // Sequence: blank, 2, 2, blank, 5, 0, 0, g, blank, space, 2
        val chosen = intArrayOf(0, 1, 1, 0, 2, 3, 3, 4, 0, 5, 1)
        val scores = FloatArray(chosen.size * numClasses) { 0.01f }
        chosen.forEachIndexed { t, cls ->
            scores[t * numClasses + cls] = 0.92f
        }

        val result = OcrPostProcessor.decodeCtc(
            scores = scores,
            timeSteps = chosen.size,
            numClasses = numClasses,
            vocab = vocab,
        )

        assertEquals("250g 2", result.text)
        assertTrue(result.confidence > 0.90f)
    }

    @Test
    fun mergeBoxes_addsMissedSecondaryLinesWithoutDuplicatingCoveredOnes() {
        val primary = listOf(
            OcrBox(20, 40, 220, 75, 0.92f),
            OcrBox(20, 100, 250, 135, 0.89f),
        )
        val secondary = listOf(
            OcrBox(22, 42, 218, 74, 0.80f), // overlaps primary[0]
            OcrBox(20, 170, 260, 205, 0.75f), // faint cursive line missed by primary
        )

        val merged = OcrPostProcessor.mergeBoxes(primary, secondary)
        assertEquals(3, merged.size)
        assertTrue(merged.any { it.top == 170 })
    }

    @Test
    fun orderBoxesReadingOrder_handlesTwoColumnCookbookWithFullWidthTitle() {
        val pageWidth = 1000
        val titleBox = OcrBox(180, 30, 820, 80)

        // Left column: Ingredients
        val left1 = OcrBox(40, 130, 400, 165)
        val left2 = OcrBox(40, 185, 380, 220)
        val left3 = OcrBox(40, 240, 410, 275)
        val left4 = OcrBox(40, 295, 360, 330)

        // Right column: Method steps
        val right1 = OcrBox(560, 132, 950, 167)
        val right2 = OcrBox(560, 187, 940, 222)
        val right3 = OcrBox(560, 242, 960, 277)
        val right4 = OcrBox(560, 297, 920, 332)

        val shuffled = listOf(right2, left3, right4, titleBox, left1, right1, left4, left2, right3)
        val ordered = OcrPostProcessor.orderBoxesReadingOrder(shuffled, pageWidth)

        assertEquals(9, ordered.size)
        // Title first
        assertEquals(titleBox, ordered[0].first())
        // Entire left column next
        assertEquals(listOf(left1, left2, left3, left4), ordered.subList(1, 5).map { it.first() })
        // Entire right column last
        assertEquals(listOf(right1, right2, right3, right4), ordered.subList(5, 9).map { it.first() })
    }

    @Test
    fun orderBoxesReadingOrder_joinsWordsOnSameLineLeftToRight() {
        val boxes = listOf(
            OcrBox(180, 52, 340, 84), // "bread flour"
            OcrBox(30, 50, 120, 82),  // "250g"
            OcrBox(30, 120, 260, 152), // "1/2 cup milk"
        )
        val rows = OcrPostProcessor.orderBoxesReadingOrder(boxes, pageWidth = 600)
        assertEquals(2, rows.size)
        assertEquals(2, rows[0].size)
        assertEquals(30, rows[0][0].left)
        assertEquals(180, rows[0][1].left)
        assertEquals(1, rows[1].size)
    }

    @Test
    fun trOcrTokenizer_decodesSentencePieceMetaspaceAndSkipsSpecialTokens() {
        val json = """
            {
              "model": {
                "type": "Unigram",
                "vocab": [
                  ["<s>", 0.0],
                  ["<pad>", 0.0],
                  ["</s>", 0.0],
                  ["<unk>", 0.0],
                  ["\u2581250", -2.1],
                  ["g", -3.4],
                  ["\u2581bread", -4.0],
                  ["\u2581flour", -4.2]
                ]
              }
            }
        """.trimIndent()

        val tokenizer = TrOcrTokenizer.fromTokenizerJson(json)
        val decoded = tokenizer.decode(listOf(0, 2, 4, 5, 6, 7, 2, 1))
        assertEquals("250g bread flour", decoded)
    }
}
