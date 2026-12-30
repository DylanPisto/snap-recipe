package com.recipesnap.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageStorageMimeTest {

    @Test
    fun detectsFileUriJpegFromMlKitDocumentScanner() {
        val mime = ImageStorage.detectMimeType(
            contentResolverType = null,
            displayName = "page_1.jpg",
            uriPath = "/data/user/0/com.recipesnap.app/cache/mlkit_docscan_ui_client/page_1.jpg",
            headerBytes = null,
        )
        assertEquals("image/jpeg", mime)
    }

    @Test
    fun detectsExtensionlessJpegViaMagicBytes() {
        val jpegMagic = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val mime = ImageStorage.detectMimeType(
            contentResolverType = null,
            displayName = "recipe",
            uriPath = "/cache/scan_capture_123",
            headerBytes = jpegMagic,
        )
        assertEquals("image/jpeg", mime)
    }

    @Test
    fun detectsExtensionlessPngAndWebpViaMagicBytes() {
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertEquals(
            "image/png",
            ImageStorage.detectMimeType("application/octet-stream", "recipe", null, pngMagic),
        )

        val webpMagic = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.US_ASCII)
        assertEquals(
            "image/webp",
            ImageStorage.detectMimeType(null, "recipe", null, webpMagic),
        )
    }

    @Test
    fun detectsPdfAndDocxViaMagicBytesAndExtensions() {
        val pdfMagic = "%PDF-1.7".toByteArray(Charsets.US_ASCII)
        assertEquals(
            "application/pdf",
            ImageStorage.detectMimeType(null, "cookbook", null, pdfMagic),
        )

        val zipMagic = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ImageStorage.detectMimeType(null, "recipes", null, zipMagic),
        )
    }
}
