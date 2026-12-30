package com.recipesnap.app.data.docs

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.recipesnap.app.data.security.SafetyGuards
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ResolvedOnlineSource(
    val downloadUrl: String,
    val suggestedFileName: String,
    val providerLabel: String,
)

data class DownloadedRecipeFile(
    val uri: Uri,
    val displayName: String,
    val providerLabel: String,
)

/**
 * Downloads recipe documents or images from Google Docs, Google Drive, Dropbox,
 * or direct HTTPS links without requiring user sign-in or accounts.
 */
object OnlineRecipeDownloader {

    private const val MAX_DOWNLOAD_BYTES = 14 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5

    private val GOOGLE_DOCS_REGEX = Regex(
        """https?://docs\.google\.com/document/(?:u/\d+/)?d/([a-zA-Z0-9_-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val GOOGLE_DRIVE_FILE_REGEX = Regex(
        """https?://drive\.google\.com/file/(?:u/\d+/)?d/([a-zA-Z0-9_-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val GOOGLE_DRIVE_ID_QUERY_REGEX = Regex(
        """[?&]id=([a-zA-Z0-9_-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val FILENAME_STAR_REGEX = Regex("""filename\*\s*=\s*UTF-8''([^;\r\n]+)""", RegexOption.IGNORE_CASE)
    private val FILENAME_QUOTED_REGEX = Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val FILENAME_PLAIN_REGEX = Regex("""filename\s*=\s*([^;\r\n]+)""", RegexOption.IGNORE_CASE)

    /**
     * Normalizes a user-pasted Google Docs, Google Drive, Dropbox, or direct HTTPS URL
     * into a direct-download target. Returns null if the URL is invalid, uses cleartext HTTP,
     * or targets a local/private network address.
     */
    fun resolveDownloadTarget(rawInput: String): ResolvedOnlineSource? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> return null
            !trimmed.contains("://") && trimmed.contains('.') -> "https://$trimmed"
            else -> return null
        }

        val parsed = runCatching { URI(withScheme) }.getOrNull() ?: return null
        if (!SafetyGuards.isSafePublicHttpsUri(parsed)) return null
        val host = parsed.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null

        // 1. Google Docs share/edit link -> export directly as .docx
        GOOGLE_DOCS_REGEX.find(withScheme)?.let { match ->
            val docId = match.groupValues[1]
            return ResolvedOnlineSource(
                downloadUrl = "https://docs.google.com/document/d/$docId/export?format=docx",
                suggestedFileName = "GoogleDoc_Recipes.docx",
                providerLabel = "Google Docs",
            )
        }

        // 2. Google Drive file link -> direct uc?export=download endpoint
        if (host == "drive.google.com" || host.endsWith(".drive.google.com")) {
            val fileId = GOOGLE_DRIVE_FILE_REGEX.find(withScheme)?.groupValues?.get(1)
                ?: GOOGLE_DRIVE_ID_QUERY_REGEX.find(withScheme)?.groupValues?.get(1)
            if (!fileId.isNullOrBlank()) {
                return ResolvedOnlineSource(
                    downloadUrl = "https://drive.google.com/uc?export=download&id=$fileId",
                    suggestedFileName = "Drive_Recipes.docx",
                    providerLabel = "Google Drive",
                )
            }
        }

        // 3. Dropbox share link -> force dl=1 direct file download
        if (host == "dropbox.com" || host.endsWith(".dropbox.com") || host == "dl.dropboxusercontent.com") {
            val directUrl = rewriteDropboxUrl(withScheme)
            val pathName = extractFileNameFromPath(parsed.path) ?: "Dropbox_Recipes.docx"
            return ResolvedOnlineSource(
                downloadUrl = directUrl,
                suggestedFileName = pathName,
                providerLabel = "Dropbox",
            )
        }

        // 4. Any other direct HTTPS public file URL
        val pathName = extractFileNameFromPath(parsed.path) ?: "Online_Recipes.docx"
        return ResolvedOnlineSource(
            downloadUrl = withScheme,
            suggestedFileName = pathName,
            providerLabel = "Online Link",
        )
    }

    internal fun rewriteDropboxUrl(url: String): String {
        val withoutFragment = url.substringBefore('#')
        val dlRegex = Regex("""([?&])dl=\d+""", RegexOption.IGNORE_CASE)
        if (dlRegex.containsMatchIn(withoutFragment)) {
            return dlRegex.replace(withoutFragment, "$1dl=1")
        }
        val separator = if (withoutFragment.contains('?')) '&' else '?'
        return "${withoutFragment}${separator}dl=1"
    }

    suspend fun downloadToCache(
        context: Context,
        rawUrl: String,
    ): Result<DownloadedRecipeFile> = withContext(Dispatchers.IO) {
        runCatching {
            val target = resolveDownloadTarget(rawUrl)
                ?: throw IllegalArgumentException(
                    "Paste a valid Google Docs, Google Drive, Dropbox, or file link."
                )

            val response = fetchFollowingRedirects(target.downloadUrl)
            if (response.bytes.isEmpty()) {
                throw IllegalStateException("The downloaded file is empty.")
            }

            if (looksLikeHtmlPage(response.contentType, response.bytes)) {
                throw IllegalStateException(
                    "Couldn't download directly — make sure the ${target.providerLabel} link is set to \"Anyone with the link\", or use \"From Drive, Dropbox or Docs\" instead."
                )
            }

            val finalName = resolveFinalFileName(
                headerFileName = parseContentDispositionFileName(response.contentDisposition),
                suggestedName = target.suggestedFileName,
                contentType = response.contentType,
                bytes = response.bytes,
            )

            val importsDir = File(context.applicationContext.cacheDir, "online_imports").apply {
                mkdirs()
            }
            // Clean up older cached downloads so cache stays small
            importsDir.listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.drop(5)
                ?.forEach { it.delete() }

            val outFile = File(importsDir, finalName)
            outFile.writeBytes(response.bytes)

            val uri = FileProvider.getUriForFile(
                context.applicationContext,
                "${context.applicationContext.packageName}.fileprovider",
                outFile,
            )

            DownloadedRecipeFile(
                uri = uri,
                displayName = finalName,
                providerLabel = target.providerLabel,
            )
        }
    }

    private data class HttpResponsePayload(
        val bytes: ByteArray,
        val contentType: String?,
        val contentDisposition: String?,
    )

    private fun fetchFollowingRedirects(startUrl: String): HttpResponsePayload {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS + 1) {
            val currentUri = runCatching { URI(currentUrl) }.getOrNull()
                ?: throw IllegalArgumentException("Invalid download URL.")
            if (!SafetyGuards.isSafePublicHttpsUri(currentUri)) {
                throw IllegalArgumentException("Only secure public HTTPS links are allowed.")
            }
            val currentHost = currentUri.host
                ?: throw IllegalArgumentException("Download URL is missing a host.")
            if (!SafetyGuards.verifyResolvedHostIsPublic(currentHost)) {
                throw IllegalArgumentException("Blocked connection to a private or local network address.")
            }

            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "SnapRecipe/1.8 Android")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect missing location header.")
                    val nextUri = currentUri.resolve(location)
                    if (!SafetyGuards.isSafePublicHttpsUri(nextUri)) {
                        throw IllegalArgumentException("Blocked unsafe redirect target.")
                    }
                    currentUrl = nextUri.toString()
                    return@repeat
                }
                if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                    throw IllegalStateException(
                        "Access denied (HTTP $code). Set link sharing to \"Anyone with the link\" or pick the file directly."
                    )
                }
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code). Check the link and try again.")
                }

                val contentType = conn.contentType
                val contentDisposition = conn.getHeaderField("Content-Disposition")
                val bytes = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > MAX_DOWNLOAD_BYTES) {
                            throw IllegalStateException("File is larger than 14 MB.")
                        }
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                }
                return HttpResponsePayload(
                    bytes = bytes,
                    contentType = contentType,
                    contentDisposition = contentDisposition,
                )
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects while downloading file.")
    }

    internal fun looksLikeHtmlPage(contentType: String?, bytes: ByteArray): Boolean {
        val ct = contentType?.lowercase(Locale.ROOT).orEmpty()
        if (ct.contains("text/html") || ct.contains("application/xhtml")) {
            return true
        }
        val prefix = bytes.take(256).toByteArray().toString(Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
        return prefix.startsWith("<!doctype html") || prefix.startsWith("<html")
    }

    internal fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        FILENAME_STAR_REGEX.find(header)?.groupValues?.get(1)?.let { encoded ->
            return runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }
                .getOrDefault(encoded)
                .trim()
                .ifBlank { null }
        }
        FILENAME_QUOTED_REGEX.find(header)?.groupValues?.get(1)?.trim()?.ifBlank { null }?.let { return it }
        FILENAME_PLAIN_REGEX.find(header)?.groupValues?.get(1)?.trim()?.trim('"')?.ifBlank { null }?.let { return it }
        return null
    }

    internal fun resolveFinalFileName(
        headerFileName: String?,
        suggestedName: String,
        contentType: String?,
        bytes: ByteArray,
    ): String {
        val raw = (headerFileName ?: suggestedName)
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .trim()
            .ifBlank { "Online_Recipes" }

        val inferredExt = inferExtension(contentType, bytes)
        val hasKnownExt = KNOWN_EXTENSIONS.any { raw.lowercase(Locale.ROOT).endsWith(".$it") }
        return when {
            hasKnownExt -> raw
            inferredExt != null -> "${raw.substringBeforeLast('.')}.$inferredExt"
            else -> "$raw.docx"
        }
    }

    private fun inferExtension(contentType: String?, bytes: ByteArray): String? {
        if (bytes.size >= 4) {
            if (bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
            ) {
                return "docx"
            }
            if (bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()
            ) {
                return "pdf"
            }
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
                return "jpg"
            }
            if (bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()
            ) {
                return "png"
            }
        }
        val ct = contentType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            ct.contains("wordprocessingml") -> "docx"
            ct.contains("pdf") -> "pdf"
            ct.contains("jpeg") -> "jpg"
            ct.contains("png") -> "png"
            ct.contains("webp") -> "webp"
            ct.contains("text/plain") -> "txt"
            ct.contains("markdown") -> "md"
            else -> null
        }
    }

    private fun extractFileNameFromPath(path: String?): String? {
        if (path.isNullOrBlank()) return null
        val segment = path.substringAfterLast('/').trim()
        if (segment.isBlank()) return null
        val lower = segment.lowercase(Locale.ROOT)
        return if (KNOWN_EXTENSIONS.any { lower.endsWith(".$it") }) segment else null
    }

    private val KNOWN_EXTENSIONS = setOf("docx", "pdf", "txt", "md", "jpg", "jpeg", "png", "webp")
}
