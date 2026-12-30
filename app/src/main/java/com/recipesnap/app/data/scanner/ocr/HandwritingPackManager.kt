package com.recipesnap.app.data.scanner.ocr

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface HandwritingPackStatus {
    data object NotInstalled : HandwritingPackStatus
    data class Downloading(
        val progressPercent: Int,
        val downloadedMb: Float,
        val totalMb: Float,
        val currentFileLabel: String,
    ) : HandwritingPackStatus

    data class Ready(val sizeMb: Float) : HandwritingPackStatus
    data class Error(val message: String) : HandwritingPackStatus
}

data class HandwritingPackFiles(
    val encoderFile: File,
    val decoderFile: File,
    val tokenizerFile: File,
)

/**
 * Downloads and manages the optional offline TrOCR Small Handwritten ONNX pack
 * (Microsoft TrOCR-small-handwritten, MIT license, quantized ONNX ~65 MB total).
 */
class HandwritingPackManager(
    context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) {
    private val packDir = File(context.applicationContext.noBackupFilesDir, "ocr_models/trocr_small_handwritten")

    private val _status = MutableStateFlow<HandwritingPackStatus>(computeInitialStatus())
    val status: StateFlow<HandwritingPackStatus> = _status.asStateFlow()

    val encoderFile: File get() = File(packDir, ENCODER_FILE)
    val decoderFile: File get() = File(packDir, DECODER_FILE)
    val tokenizerFile: File get() = File(packDir, TOKENIZER_FILE)

    fun isInstalled(): Boolean {
        return encoderFile.isFile && encoderFile.length() > MIN_ENCODER_BYTES &&
            decoderFile.isFile && decoderFile.length() > MIN_DECODER_BYTES &&
            tokenizerFile.isFile && tokenizerFile.length() > MIN_TOKENIZER_BYTES
    }

    fun getPackFilesOrNull(): HandwritingPackFiles? {
        if (!isInstalled()) return null
        return HandwritingPackFiles(
            encoderFile = encoderFile,
            decoderFile = decoderFile,
            tokenizerFile = tokenizerFile,
        )
    }

    fun refreshStatus(): HandwritingPackStatus {
        val current = _status.value
        if (current is HandwritingPackStatus.Downloading) return current
        val next = computeInitialStatus()
        _status.value = next
        return next
    }

    private fun computeInitialStatus(): HandwritingPackStatus {
        return if (isInstalled()) {
            val totalBytes = encoderFile.length() + decoderFile.length() + tokenizerFile.length()
            HandwritingPackStatus.Ready(sizeMb = totalBytes / BYTES_PER_MB)
        } else {
            HandwritingPackStatus.NotInstalled
        }
    }

    suspend fun downloadPack(): HandwritingPackStatus = withContext(Dispatchers.IO) {
        if (isInstalled()) {
            return@withContext refreshStatus()
        }
        if (_status.value is HandwritingPackStatus.Downloading) {
            return@withContext _status.value
        }

        packDir.mkdirs()

        val filesToFetch = listOf(
            PackAsset(
                fileName = TOKENIZER_FILE,
                label = "Vocabulary",
                url = "$HF_BASE_URL/tokenizer.json",
                estimatedBytes = 4_500_000L,
                minBytes = MIN_TOKENIZER_BYTES,
            ),
            PackAsset(
                fileName = ENCODER_FILE,
                label = "Vision Encoder",
                url = "$HF_BASE_URL/onnx/encoder_model_quantized.onnx",
                estimatedBytes = 23_100_000L,
                minBytes = MIN_ENCODER_BYTES,
            ),
            PackAsset(
                fileName = DECODER_FILE,
                label = "Handwriting Decoder",
                url = "$HF_BASE_URL/onnx/decoder_model_quantized.onnx",
                estimatedBytes = 40_200_000L,
                minBytes = MIN_DECODER_BYTES,
            ),
        )

        val estimatedTotalBytes = filesToFetch.sumOf { it.estimatedBytes }
        var completedPriorBytes = 0L

        return@withContext try {
            for (asset in filesToFetch) {
                val dest = File(packDir, asset.fileName)
                if (dest.isFile && dest.length() > asset.minBytes) {
                    completedPriorBytes += dest.length()
                    continue
                }

                val tmp = File(packDir, "${asset.fileName}.tmp")
                if (tmp.exists()) tmp.delete()

                val request = Request.Builder().url(asset.url).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Download failed (${response.code}) for ${asset.label}")
                    }
                    val body = response.body
                        ?: throw IllegalStateException("Empty response for ${asset.label}")
                    val contentLen = body.contentLength().takeIf { it > 0L } ?: asset.estimatedBytes
                    val runningTotal = (completedPriorBytes + contentLen +
                        filesToFetch.dropWhile { it.fileName != asset.fileName }
                            .drop(1)
                            .sumOf { it.estimatedBytes })
                        .coerceAtLeast(estimatedTotalBytes)

                    var fileBytesRead = 0L
                    var lastReportTime = 0L
                    body.byteStream().use { input ->
                        tmp.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                output.write(buf, 0, read)
                                fileBytesRead += read
                                val now = System.currentTimeMillis()
                                if (now - lastReportTime >= 180L) {
                                    lastReportTime = now
                                    val totalSoFar = completedPriorBytes + fileBytesRead
                                    val pct = ((totalSoFar * 100L) / runningTotal).toInt().coerceIn(1, 99)
                                    _status.value = HandwritingPackStatus.Downloading(
                                        progressPercent = pct,
                                        downloadedMb = totalSoFar / BYTES_PER_MB,
                                        totalMb = runningTotal / BYTES_PER_MB,
                                        currentFileLabel = asset.label,
                                    )
                                }
                            }
                        }
                    }

                    if (tmp.length() <= asset.minBytes) {
                        tmp.delete()
                        throw IllegalStateException("Downloaded file was incomplete (${asset.label})")
                    }
                    if (dest.exists()) dest.delete()
                    if (!tmp.renameTo(dest)) {
                        tmp.delete()
                        throw IllegalStateException("Couldn't save ${asset.label} to storage")
                    }
                    completedPriorBytes += dest.length()
                }
            }

            val ready = computeInitialStatus()
            _status.value = ready
            ready
        } catch (t: Throwable) {
            // Clean up any partial .tmp files while leaving already-finished files for fast resume
            packDir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
            val err = HandwritingPackStatus.Error(
                t.localizedMessage ?: "Couldn't download Handwriting Pack. Check your connection and try again."
            )
            _status.value = err
            err
        }
    }

    suspend fun removePack(): HandwritingPackStatus = withContext(Dispatchers.IO) {
        runCatching {
            packDir.listFiles()?.forEach { it.delete() }
        }
        val next = HandwritingPackStatus.NotInstalled
        _status.value = next
        next
    }

    private data class PackAsset(
        val fileName: String,
        val label: String,
        val url: String,
        val estimatedBytes: Long,
        val minBytes: Long,
    )

    companion object {
        private const val HF_BASE_URL =
            "https://huggingface.co/Xenova/trocr-small-handwritten/resolve/main"
        private const val ENCODER_FILE = "encoder_model_quantized.onnx"
        private const val DECODER_FILE = "decoder_model_quantized.onnx"
        private const val TOKENIZER_FILE = "tokenizer.json"

        private const val MIN_ENCODER_BYTES = 10_000_000L
        private const val MIN_DECODER_BYTES = 15_000_000L
        private const val MIN_TOKENIZER_BYTES = 500_000L
        private const val BYTES_PER_MB = 1024f * 1024f
        const val APPROX_PACK_SIZE_MB = 65
    }
}
