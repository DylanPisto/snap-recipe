package com.recipesnap.app.data.docs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineRecipeDownloaderTest {

    @Test
    fun resolvesGoogleDocsShareUrlToDocxExport() {
        val resolved = OnlineRecipeDownloader.resolveDownloadTarget(
            "https://docs.google.com/document/d/1AbCdEfGhIjKlMnOpQrStUvWxYz/edit?usp=sharing"
        )
        assertNotNull(resolved)
        assertEquals(
            "https://docs.google.com/document/d/1AbCdEfGhIjKlMnOpQrStUvWxYz/export?format=docx",
            resolved!!.downloadUrl,
        )
        assertEquals("Google Docs", resolved.providerLabel)
        assertTrue(resolved.suggestedFileName.endsWith(".docx"))
    }

    @Test
    fun resolvesGoogleDriveFileAndOpenUrls() {
        val fileLink = OnlineRecipeDownloader.resolveDownloadTarget(
            "https://drive.google.com/file/d/9ZyXwVuTsRqPoNmLkJi/view?usp=drivesdk"
        )
        assertNotNull(fileLink)
        assertEquals(
            "https://drive.google.com/uc?export=download&id=9ZyXwVuTsRqPoNmLkJi",
            fileLink!!.downloadUrl,
        )
        assertEquals("Google Drive", fileLink.providerLabel)

        val openLink = OnlineRecipeDownloader.resolveDownloadTarget(
            "https://drive.google.com/open?id=12345abcde"
        )
        assertNotNull(openLink)
        assertEquals(
            "https://drive.google.com/uc?export=download&id=12345abcde",
            openLink!!.downloadUrl,
        )
    }

    @Test
    fun rewritesDropboxShareLinksToDirectDownload() {
        val withDl0 = OnlineRecipeDownloader.resolveDownloadTarget(
            "https://www.dropbox.com/scl/fi/abc123/Family_Cookbook.docx?rlkey=xyz&dl=0"
        )
        assertNotNull(withDl0)
        assertEquals(
            "https://www.dropbox.com/scl/fi/abc123/Family_Cookbook.docx?rlkey=xyz&dl=1",
            withDl0!!.downloadUrl,
        )
        assertEquals("Dropbox", withDl0.providerLabel)
        assertEquals("Family_Cookbook.docx", withDl0.suggestedFileName)

        val withoutDl = OnlineRecipeDownloader.resolveDownloadTarget(
            "https://www.dropbox.com/s/xyz987/grandma_cards.pdf"
        )
        assertNotNull(withoutDl)
        assertEquals(
            "https://www.dropbox.com/s/xyz987/grandma_cards.pdf?dl=1",
            withoutDl!!.downloadUrl,
        )
        assertEquals("grandma_cards.pdf", withoutDl.suggestedFileName)
    }

    @Test
    fun rejectsUnsafeSchemesAndBlankInput() {
        assertNull(OnlineRecipeDownloader.resolveDownloadTarget(""))
        assertNull(OnlineRecipeDownloader.resolveDownloadTarget("file:///etc/passwd"))
        assertNull(OnlineRecipeDownloader.resolveDownloadTarget("javascript:alert(1)"))
    }

    @Test
    fun detectsHtmlLoginPagesVsValidFiles() {
        assertTrue(
            OnlineRecipeDownloader.looksLikeHtmlPage("text/html; charset=utf-8", "hello".toByteArray())
        )
        assertTrue(
            OnlineRecipeDownloader.looksLikeHtmlPage(null, "  <!DOCTYPE html><html>Sign in</html>".toByteArray())
        )
        assertFalse(
            OnlineRecipeDownloader.looksLikeHtmlPage(
                "application/pdf",
                "%PDF-1.7\n...".toByteArray(),
            )
        )
    }

    @Test
    fun infersExtensionFromMagicBytesAndContentDisposition() {
        val pdfBytes = byteArrayOf('%'.code.toByte(), 'P'.code.toByte(), 'D'.code.toByte(), 'F'.code.toByte())
        val name = OnlineRecipeDownloader.resolveFinalFileName(
            headerFileName = OnlineRecipeDownloader.parseContentDispositionFileName(
                "attachment; filename=\"My Recipes\""
            ),
            suggestedName = "Drive_Recipes.docx",
            contentType = "application/octet-stream",
            bytes = pdfBytes,
        )
        assertEquals("My Recipes.pdf", name)
    }
}
