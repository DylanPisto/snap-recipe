package com.recipesnap.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class PreparedScanMedia {
    data class Image(
        val jpegBytes: ByteArray,
        val base64Jpeg: String,
        val mimeType: String = "image/jpeg",
        val persistedFilePath: String
    ) : PreparedScanMedia()

    data class Document(
        val base64Data: String,
        val mimeType: String,
        val displayName: String
    ) : PreparedScanMedia()

    data class PlainText(
        val textContent: String,
        val displayName: String
    ) : PreparedScanMedia()
}

class ImageStorage(private val context: Context) {
    private val appContext: Context = context.applicationContext

    fun createTempCameraCaptureUri(): Uri {
        val scansDir = File(appContext.cacheDir, "scans").apply { mkdirs() }
        val file = File(scansDir, "capture_${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file
        )
    }

    suspend fun prepareScanMedia(sourceUri: Uri): PreparedScanMedia = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(sourceUri) ?: "recipe"
        val mimeType = resolveMimeType(sourceUri, displayName)
        when {
            mimeType.startsWith(GOOGLE_APPS_MIME_PREFIX) ->
                prepareVirtualDriveDocument(sourceUri, displayName)
            mimeType.startsWith("image/") ->
                prepareScanImage(sourceUri)
            mimeType.startsWith("text/") ->
                preparePlainText(sourceUri, displayName)
            else ->
                prepareDocument(sourceUri, mimeType, displayName)
        }
    }

    suspend fun prepareScanImage(
        sourceUri: Uri,
        maxDimensionPx: Int = 2048,
        jpegQuality: Int = 90
    ): PreparedScanMedia.Image = withContext(Dispatchers.IO) {
        val orientation = readExifOrientation(sourceUri)
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        val boundsStream = appContext.contentResolver.openInputStream(sourceUri)
            ?: throw IllegalArgumentException("Unable to read selected image.")
        boundsStream.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Selected file is not a valid image.")
        }

        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        val decoded = appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        } ?: throw IllegalArgumentException("Failed to decode selected image.")

        val oriented = applyExifOrientation(decoded, orientation)
        val scaled = scaleDownIfNeeded(oriented, maxDimensionPx)

        val jpegBytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
            out.toByteArray()
        }

        if (scaled !== oriented) {
            scaled.recycle()
        }
        if (oriented !== decoded) {
            oriented.recycle()
        }
        decoded.recycle()

        val imagesDir = File(appContext.filesDir, "recipe_images").apply { mkdirs() }
        val savedFile = File(imagesDir, "recipe_${UUID.randomUUID()}.jpg")
        FileOutputStream(savedFile).use { out ->
            out.write(jpegBytes)
        }

        val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        PreparedScanMedia.Image(
            jpegBytes = jpegBytes,
            base64Jpeg = base64,
            mimeType = "image/jpeg",
            persistedFilePath = savedFile.absolutePath
        )
    }

    private fun prepareDocument(
        sourceUri: Uri,
        mimeType: String,
        displayName: String
    ): PreparedScanMedia {
        val directBytes = runCatching {
            appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
        }.getOrNull()
        if (directBytes == null) {
            return prepareVirtualDriveDocument(sourceUri, displayName)
        }
        return buildDocumentMedia(directBytes, mimeType, displayName)
    }

    private fun prepareVirtualDriveDocument(
        sourceUri: Uri,
        displayName: String
    ): PreparedScanMedia {
        val resolver = appContext.contentResolver
        val advertisedTypes = runCatching {
            resolver.getStreamTypes(sourceUri, "*/*")
                ?.map { it.lowercase(Locale.ROOT) }
                ?: emptyList()
        }.getOrDefault(emptyList())

        val candidateTypes = buildList {
            for (preferred in PREFERRED_VIRTUAL_EXPORT_TYPES) {
                if (advertisedTypes.isEmpty() || advertisedTypes.contains(preferred)) {
                    add(preferred)
                }
            }
            for (advertised in advertisedTypes) {
                if (!contains(advertised)) {
                    add(advertised)
                }
            }
            for (preferred in PREFERRED_VIRTUAL_EXPORT_TYPES) {
                if (!contains(preferred)) {
                    add(preferred)
                }
            }
        }

        for (exportType in candidateTypes) {
            val bytes = runCatching {
                resolver.openTypedAssetFileDescriptor(sourceUri, exportType, null)?.use { afd ->
                    afd.createInputStream().use { it.readBytes() }
                }
            }.getOrNull()

            if (bytes != null && bytes.isNotEmpty()) {
                if (exportType.startsWith("text/")) {
                    val text = String(bytes, Charsets.UTF_8).trim()
                    if (text.isNotEmpty()) {
                        return PreparedScanMedia.PlainText(
                            textContent = text.take(MAX_TEXT_CHARS),
                            displayName = displayName
                        )
                    }
                } else {
                    return buildDocumentMedia(bytes, exportType, displayName)
                }
            }
        }

        throw IllegalArgumentException(
            "Unable to download that Google Drive file. Try saving it as a Google Doc, PDF, DOCX, or photo."
        )
    }

    private fun buildDocumentMedia(
        bytes: ByteArray,
        mimeType: String,
        displayName: String
    ): PreparedScanMedia.Document {
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("Selected document is empty.")
        }
        if (bytes.size > MAX_INLINE_DOC_BYTES) {
            throw IllegalArgumentException("Document is larger than 14 MB. Please pick a smaller file.")
        }
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return PreparedScanMedia.Document(
            base64Data = base64,
            mimeType = mimeType,
            displayName = displayName
        )
    }

    private fun preparePlainText(sourceUri: Uri, displayName: String): PreparedScanMedia.PlainText {
        val bytes = appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Unable to read selected text file.")
        val text = String(bytes, Charsets.UTF_8).trim()
        if (text.isEmpty()) {
            throw IllegalArgumentException("Selected text file is empty.")
        }
        return PreparedScanMedia.PlainText(
            textContent = text.take(MAX_TEXT_CHARS),
            displayName = displayName
        )
    }

    fun deleteImageFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.name == "recipe_images") {
                file.delete()
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun resolveMimeType(uri: Uri, displayName: String): String {
        val resolved = appContext.contentResolver.getType(uri)?.lowercase(Locale.ROOT)
        if (!resolved.isNullOrBlank() && resolved != "application/octet-stream") {
            return resolved
        }
        val lowerName = displayName.lowercase(Locale.ROOT)
        return when {
            lowerName.endsWith(".gdoc") -> GOOGLE_DOC_MIME_TYPE
            lowerName.endsWith(".pdf") -> "application/pdf"
            lowerName.endsWith(".txt") || lowerName.endsWith(".md") -> "text/plain"
            lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") -> "image/jpeg"
            lowerName.endsWith(".png") -> "image/png"
            lowerName.endsWith(".webp") -> "image/webp"
            lowerName.endsWith(".docx") -> DOCX_MIME_TYPE
            else -> "application/pdf"
        }
    }

    private fun readExifOrientation(uri: Uri): Int {
        return runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val longest = max(width, height)
        while (longest / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    companion object {
        private const val GOOGLE_APPS_MIME_PREFIX = "application/vnd.google-apps."
        private const val GOOGLE_DOC_MIME_TYPE = "application/vnd.google-apps.document"
        private const val DOCX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        private const val MAX_INLINE_DOC_BYTES = 14 * 1024 * 1024
        private const val MAX_TEXT_CHARS = 120_000
        private val PREFERRED_VIRTUAL_EXPORT_TYPES = listOf(
            DOCX_MIME_TYPE,
            "text/plain",
            "application/pdf"
        )
    }
}
