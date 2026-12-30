package com.recipesnap.app.data.security

import com.recipesnap.app.data.docs.OnlineRecipeDownloader
import java.io.ByteArrayInputStream
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGuardsTest {

    @Test
    fun blocksCleartextHttpAndPrivateLanUrls() {
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("http://example.com/recipe.docx")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("https://localhost/recipe.docx")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("https://127.0.0.1/recipe.docx")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("https://192.168.1.10/recipe.docx")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("https://10.0.0.5/recipe.docx")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("https://169.254.169.254/latest/meta-data")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("https://router.local/file.pdf")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("https://user:pass@example.com/file.pdf")))
        assertFalse(SafetyGuards.isSafePublicHttpsUri(URI("file:///etc/passwd")))

        assertTrue(SafetyGuards.isSafePublicHttpsUri(URI("https://docs.google.com/document/d/abc123/edit")))
        assertTrue(SafetyGuards.isSafePublicHttpsUri(URI("https://www.dropbox.com/s/xyz/cookbook.docx?dl=0")))
    }

    @Test
    fun onlineDownloaderRejectsHttpAndLocalLinks() {
        assertNull(OnlineRecipeDownloader.resolveDownloadTarget("http://docs.google.com/document/d/abc123/edit"))
        assertNull(OnlineRecipeDownloader.resolveDownloadTarget("https://192.168.0.1/secret.pdf"))
        assertNull(OnlineRecipeDownloader.resolveDownloadTarget("https://localhost:8080/recipes.docx"))
        assertNotNull(OnlineRecipeDownloader.resolveDownloadTarget("https://docs.google.com/document/d/abc123/edit"))
    }

    @Test
    fun boundedReaderAllowsSafePayloadAndRejectsOverflow() {
        val okData = ByteArray(1024) { 42 }
        val read = SafetyGuards.readBoundedBytes(ByteArrayInputStream(okData), maxBytes = 2048, label = "Test")
        assertEquals(1024, read.size)

        var threw = false
        try {
            SafetyGuards.readBoundedBytes(ByteArrayInputStream(ByteArray(4096)), maxBytes = 1024, label = "Bomb")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected bounded reader to reject oversized stream", threw)
    }
}
