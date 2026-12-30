package com.recipesnap.app.data.scanner

import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.local.ImageStorage
import com.recipesnap.app.data.local.NormalizedCropRect
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SquareCropAndLowercaseTest {

    @Test
    fun mapsSquarePreviewCutoutToSquarePixelsOnPortraitCameraPhoto() {
        // Phone viewport: 1080x2400 (aspect 0.45), square box 86% wide = 928.8x928.8 centered vertically
        val viewportW = 1080f
        val viewportH = 2400f
        val square = viewportW * 0.86f
        val left = (viewportW - square) * 0.5f
        val top = (viewportH - square) * 0.5f
        val cropRect = NormalizedCropRect(
            left = left / viewportW,
            top = top / viewportH,
            right = (left + square) / viewportW,
            bottom = (top + square) / viewportH,
            viewportAspectRatio = viewportW / viewportH,
        )

        // Typical oriented portrait camera capture: 3000x4000 (3:4, wider than 9:20 viewport)
        val box = ImageStorage.computeVisibleCropPixels(
            imageWidth = 3000,
            imageHeight = 4000,
            cropRect = cropRect,
        )

        assertNotNull(box)
        box!!
        assertTrue("Cropped box should be square (got ${box.width}x${box.height})", abs(box.width - box.height) <= 2)
        assertTrue("Cropped box should be inside image bounds", box.left >= 0 && box.top >= 0)
        assertTrue(box.left + box.width <= 3000 && box.top + box.height <= 4000)
        // Centered horizontally around 1500
        assertTrue(abs((box.left + box.width / 2) - 1500) <= 2)
    }

    @Test
    fun convertsAllCapsScannedRecipeToLowercaseByDefault() {
        val raw = """
            CHOCOLATE CHIP COOKIES
            INGREDIENTS
            200G PLAIN FLOUR
            100G UNSALTED BUTTER
            1 TBSP VANILLA EXTRACT
            METHOD
            1. PREHEAT OVEN TO 180°C AND LINE A TRAY.
            2. MIX BUTTER AND FLOUR THEN BAKE FOR 12 MINS.
        """.trimIndent()

        val result = OfflineRecipeParser.parse(raw)
        assertTrue(result is ScanResult.Success)
        val draft = (result as ScanResult.Success).draft

        assertEquals("chocolate chip cookies", draft.title)
        assertEquals("200g", draft.ingredients[0].quantity)
        assertEquals("plain flour", draft.ingredients[0].name)
        assertEquals("100g", draft.ingredients[1].quantity)
        assertEquals("unsalted butter", draft.ingredients[1].name)
        assertEquals("1 tbsp", draft.ingredients[2].quantity)
        assertEquals("vanilla extract", draft.ingredients[2].name)
        assertEquals("preheat oven to 180°C and line a tray.", draft.steps[0])
        assertEquals("mix butter and flour then bake for 12 mins.", draft.steps[1])
    }

    @Test
    fun lowercasesAllCapsWordsInsideMixedCaseLinesWhileKeepingNormalCase() {
        assertEquals(
            "Add 200g plain flour and whisk well.",
            ScannedTextNormalizer.normalizeCapitalsToLowercase("Add 200G PLAIN FLOUR and whisk well."),
        )
        assertEquals(
            "Shellfish Bisque",
            ScannedTextNormalizer.normalizeCapitalsToLowercase("Shellfish Bisque"),
        )
        assertEquals(
            "bake at 350°F for 20 minutes",
            ScannedTextNormalizer.normalizeCapitalsToLowercase("BAKE AT 350°F FOR 20 MINUTES"),
        )
    }
}
