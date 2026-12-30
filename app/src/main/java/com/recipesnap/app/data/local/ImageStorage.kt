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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val viewportAspectRatio: Float,
)

data class PixelCropBox(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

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
        jpegQuality: Int = 90,
        cropRect: NormalizedCropRect? = null,
    ): PreparedScanMedia.Image = withContext(Dispatchers.IO) {
        val orientation = readExifOrientation(sourceUri)
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        val boundsStream = openUriInputStream(sourceUri)
            ?: throw IllegalArgumentException("Unable to read selected image.")
        boundsStream.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Selected file is not a valid image.")
        }

        // Decode at higher resolution when cropping to a square so the cropped region stays crisp for OCR.
        val decodeTargetPx = if (cropRect != null) maxDimensionPx * 2 else maxDimensionPx
        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, decodeTargetPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        val decoded = openUriInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        } ?: throw IllegalArgumentException("Failed to decode selected image.")

        val oriented = applyExifOrientation(decoded, orientation)
        val cropped = if (cropRect != null) {
            val box = computeVisibleCropPixels(oriented.width, oriented.height, cropRect)
            if (box != null && box.width >= 32 && box.height >= 32) {
                Bitmap.createBitmap(oriented, box.left, box.top, box.width, box.height)
            } else {
                oriented
            }
        } else {
            oriented
        }
        val scaled = scaleDownIfNeeded(cropped, maxDimensionPx)

        val jpegBytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
            out.toByteArray()
        }

        if (scaled !== cropped) {
            scaled.recycle()
        }
        if (cropped !== oriented) {
            cropped.recycle()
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
            openUriInputStream(sourceUri)?.use { it.readBytes() }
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
        val bytes = openUriInputStream(sourceUri)?.use { it.readBytes() }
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

    private fun openUriInputStream(uri: Uri): InputStream? {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path ?: return null
            val file = File(path)
            return if (file.exists() && file.isFile) FileInputStream(file) else null
        }
        return appContext.contentResolver.openInputStream(uri)
    }

    private fun readHeaderBytes(uri: Uri): ByteArray? {
        return runCatching {
            openUriInputStream(uri)?.use { input ->
                val buf = ByteArray(16)
                val read = input.read(buf)
                if (read > 0) buf.copyOf(read) else null
            }
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        val queried = runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }

        if (queried != null) return queried

        return uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() }
    }

    private fun resolveMimeType(uri: Uri, displayName: String): String {
        val contentType = runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
        val quickGuess = detectMimeType(
            contentResolverType = contentType,
            displayName = displayName,
            uriPath = uri.path,
            headerBytes = null,
        )
        if (quickGuess != null) return quickGuess

        val headerBytes = readHeaderBytes(uri)
        return detectMimeType(
            contentResolverType = contentType,
            displayName = displayName,
            uriPath = uri.path,
            headerBytes = headerBytes,
        ) ?: "application/pdf"
    }

    private fun readExifOrientation(uri: Uri): Int {
        return runCatching {
            openUriInputStream(uri)?.use { input ->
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

        internal fun detectMimeType(
            contentResolverType: String?,
            displayName: String,
            uriPath: String?,
            headerBytes: ByteArray?,
        ): String? {
            val resolved = contentResolverType?.trim()?.lowercase(Locale.ROOT)
            if (!resolved.isNullOrBlank() && resolved != "application/octet-stream" && resolved != "*/*") {
                return resolved
            }

            for (candidate in listOf(displayName, uriPath.orEmpty())) {
                val lower = candidate.lowercase(Locale.ROOT)
                when {
                    lower.endsWith(".gdoc") -> return GOOGLE_DOC_MIME_TYPE
                    lower.endsWith(".pdf") -> return "application/pdf"
                    lower.endsWith(".txt") || lower.endsWith(".md") -> return "text/plain"
                    lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> return "image/jpeg"
                    lower.endsWith(".png") -> return "image/png"
                    lower.endsWith(".webp") -> return "image/webp"
                    lower.endsWith(".heic") || lower.endsWith(".heif") -> return "image/heic"
                    lower.endsWith(".bmp") -> return "image/bmp"
                    lower.endsWith(".docx") -> return DOCX_MIME_TYPE
                }
            }

            val bytes = headerBytes ?: return null
            if (bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()
            ) {
                return "image/jpeg"
            }
            if (bytes.size >= 4 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte()
            ) {
                return "image/png"
            }
            if (bytes.size >= 12 &&
                bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() &&
                bytes[11] == 'P'.code.toByte()
            ) {
                return "image/webp"
            }
            if (bytes.size >= 4 &&
                bytes[0] == '%'.code.toByte() &&
                bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'D'.code.toByte() &&
                bytes[3] == 'F'.code.toByte()
            ) {
                return "application/pdf"
            }
            if (bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() &&
                bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() &&
                bytes[3] == 0x04.toByte()
            ) {
                return DOCX_MIME_TYPE
            }
            return null
        }

        /**
         * Maps a normalized crop rect from a [androidx.camera.view.PreviewView.ScaleType.FILL_CENTER]
         * camera preview onto the oriented captured bitmap's pixel coordinates.
         */
        fun computeVisibleCropPixels(
            imageWidth: Int,
            imageHeight: Int,
            cropRect: NormalizedCropRect,
        ): PixelCropBox? {
            if (imageWidth <= 0 || imageHeight <= 0 || cropRect.viewportAspectRatio <= 0f) {
                return null
            }
            val normLeft = cropRect.left.coerceIn(0f, 1f)
            val normTop = cropRect.top.coerceIn(0f, 1f)
            val normRight = cropRect.right.coerceIn(0f, 1f)
            val normBottom = cropRect.bottom.coerceIn(0f, 1f)
            if (normRight <= normLeft || normBottom <= normTop) return null

            val imageAspect = imageWidth.toFloat() / imageHeight.toFloat()
            val viewportAspect = cropRect.viewportAspectRatio

            val visibleWidth: Float
            val visibleHeight: Float
            val offsetX: Float
            val offsetY: Float

            if (imageAspect > viewportAspect) {
                // Captured photo is wider than the preview viewport -> PreviewView crops left/right.
                visibleHeight = imageHeight.toFloat()
                visibleWidth = visibleHeight * viewportAspect
                offsetX = (imageWidth - visibleWidth) * 0.5f
                offsetY = 0f
            } else {
                // Captured photo is taller than (or matches) preview viewport -> PreviewView crops top/bottom.
                visibleWidth = imageWidth.toFloat()
                visibleHeight = visibleWidth / viewportAspect
                offsetX = 0f
                offsetY = (imageHeight - visibleHeight) * 0.5f
            }

            val pxLeft = (offsetX + normLeft * visibleWidth).roundToInt().coerceIn(0, imageWidth - 1)
            val pxTop = (offsetY + normTop * visibleHeight).roundToInt().coerceIn(0, imageHeight - 1)
            val pxRight = (offsetX + normRight * visibleWidth).roundToInt().coerceIn(pxLeft + 1, imageWidth)
            val pxBottom = (offsetY + normBottom * visibleHeight).roundToInt().coerceIn(pxTop + 1, imageHeight)

            return PixelCropBox(
                left = pxLeft,
                top = pxTop,
                width = pxRight - pxLeft,
                height = pxBottom - pxTop,
            )
        }
    }
}
