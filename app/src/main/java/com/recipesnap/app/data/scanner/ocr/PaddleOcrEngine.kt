package com.recipesnap.app.data.scanner.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Baked-in offline PaddleOCR v5 Mobile engine (PP-OCRv5_mobile_det + en_PP-OCRv5_mobile_rec,
 * Apache 2.0) running on Android via ONNX Runtime.
 */
class PaddleOcrEngine(context: Context) {

    private val appContext = context.applicationContext
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    @Volatile
    private var detSession: OrtSession? = null

    @Volatile
    private var recSession: OrtSession? = null

    @Volatile
    private var vocab: List<String>? = null

    private val lock = Any()

    fun isAvailable(): Boolean {
        return runCatching {
            val assets = appContext.assets.list(ASSET_DIR)?.toSet().orEmpty()
            DET_MODEL_NAME in assets && REC_MODEL_NAME in assets && DICT_NAME in assets
        }.getOrDefault(false)
    }

    private fun ensureLoaded(): Boolean {
        if (detSession != null && recSession != null && vocab != null) return true
        synchronized(lock) {
            if (detSession != null && recSession != null && vocab != null) return true
            return runCatching {
                val detFile = ensureAssetCopied(DET_MODEL_NAME)
                val recFile = ensureAssetCopied(REC_MODEL_NAME)
                val dictLines = appContext.assets.open("$ASSET_DIR/$DICT_NAME")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readLines() }

                // PP-OCRv5 English CTC output has 438 classes:
                // 0 = blank, 1..436 = dictionary characters, 437 = space
                val builtVocab = buildList(dictLines.size + 2) {
                    add("")
                    addAll(dictLines)
                    add(" ")
                }

                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(threads)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }

                detSession = env.createSession(detFile.absolutePath, opts)
                recSession = env.createSession(recFile.absolutePath, opts)
                vocab = builtVocab
                true
            }.getOrDefault(false)
        }
    }

    private fun ensureAssetCopied(fileName: String): File {
        val dir = File(appContext.cacheDir, "ocr_assets").apply { mkdirs() }
        val target = File(dir, fileName)
        if (target.exists() && target.length() > 1024L) {
            return target
        }
        val tmp = File(dir, "$fileName.tmp")
        appContext.assets.open("$ASSET_DIR/$fileName").use { input ->
            tmp.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }
        if (target.exists()) target.delete()
        tmp.renameTo(target)
        return target
    }

    fun detectBoxes(bitmap: Bitmap): List<OcrBox> {
        if (!ensureLoaded()) return emptyList()
        val session = detSession ?: return emptyList()

        val origW = bitmap.width
        val origH = bitmap.height
        if (origW <= 0 || origH <= 0) return emptyList()

        val ratio = min(1f, DET_MAX_SIDE.toFloat() / max(origW, origH).toFloat())
        val targetW = max(32, ((origW * ratio) / 32f).roundToInt() * 32)
        val targetH = max(32, ((origH * ratio) / 32f).roundToInt() * 32)

        val resized = if (targetW == origW && targetH == origH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }

        return try {
            val pixels = IntArray(targetW * targetH)
            resized.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)

            val planeSize = targetW * targetH
            val inputBuffer = FloatArray(3 * planeSize)
            // PP-OCRv5 Det expects BGR channel order with ImageNet mean/std
            for (i in 0 until planeSize) {
                val px = pixels[i]
                val r = ((px shr 16) and 0xFF) / 255f
                val g = ((px shr 8) and 0xFF) / 255f
                val b = (px and 0xFF) / 255f
                inputBuffer[i] = (b - DET_MEAN_0) / DET_STD_0
                inputBuffer[planeSize + i] = (g - DET_MEAN_1) / DET_STD_1
                inputBuffer[2 * planeSize + i] = (r - DET_MEAN_2) / DET_STD_2
            }

            val shape = longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
            val inputName = session.inputNames.firstOrNull() ?: "x"
            OnnxTensor.createTensor(env, FloatBuffer.wrap(inputBuffer), shape).use { tensor ->
                session.run(mapOf(inputName to tensor)).use { results ->
                    val outputTensor = results[0] as? OnnxTensor ?: return emptyList()
                    val outBuffer = outputTensor.floatBuffer ?: return emptyList()
                    val probMap = FloatArray(outBuffer.remaining())
                    outBuffer.get(probMap)
                    OcrPostProcessor.extractTextBoxes(
                        probMap = probMap,
                        mapWidth = targetW,
                        mapHeight = targetH,
                        origWidth = origW,
                        origHeight = origH,
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            if (resized !== bitmap) {
                resized.recycle()
            }
        }
    }

    fun recognizeLine(crop: Bitmap): OcrDecodeResult {
        if (!ensureLoaded()) return OcrDecodeResult("", 0f)
        val session = recSession ?: return OcrDecodeResult("", 0f)
        val dictionary = vocab ?: return OcrDecodeResult("", 0f)

        val srcW = crop.width
        val srcH = crop.height
        if (srcW <= 0 || srcH <= 0) return OcrDecodeResult("", 0f)

        val targetH = REC_HEIGHT
        val targetW = ((srcW.toFloat() * targetH) / srcH.toFloat())
            .roundToInt()
            .coerceIn(REC_MIN_WIDTH, REC_MAX_WIDTH)

        val resized = Bitmap.createScaledBitmap(crop, targetW, targetH, true)
        return try {
            val pixels = IntArray(targetW * targetH)
            resized.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)

            val planeSize = targetW * targetH
            val inputBuffer = FloatArray(3 * planeSize)
            // PP-OCRv5 Rec expects BGR normalized to [-1, 1]
            for (i in 0 until planeSize) {
                val px = pixels[i]
                val r = ((px shr 16) and 0xFF) / 255f
                val g = ((px shr 8) and 0xFF) / 255f
                val b = (px and 0xFF) / 255f
                inputBuffer[i] = (b - 0.5f) / 0.5f
                inputBuffer[planeSize + i] = (g - 0.5f) / 0.5f
                inputBuffer[2 * planeSize + i] = (r - 0.5f) / 0.5f
            }

            val shape = longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
            val inputName = session.inputNames.firstOrNull() ?: "x"
            OnnxTensor.createTensor(env, FloatBuffer.wrap(inputBuffer), shape).use { tensor ->
                session.run(mapOf(inputName to tensor)).use { results ->
                    val outputTensor = results[0] as? OnnxTensor ?: return OcrDecodeResult("", 0f)
                    val outShape = outputTensor.info.shape
                    if (outShape.size < 3) return OcrDecodeResult("", 0f)
                    val timeSteps = outShape[1].toInt()
                    val numClasses = outShape[2].toInt()
                    val outBuffer = outputTensor.floatBuffer ?: return OcrDecodeResult("", 0f)
                    val logits = FloatArray(outBuffer.remaining())
                    outBuffer.get(logits)
                    OcrPostProcessor.decodeCtc(
                        scores = logits,
                        timeSteps = timeSteps,
                        numClasses = numClasses,
                        vocab = dictionary,
                    )
                }
            }
        } catch (_: Throwable) {
            OcrDecodeResult("", 0f)
        } finally {
            resized.recycle()
        }
    }

    fun cropBox(bitmap: Bitmap, box: OcrBox, horizontalPadRatio: Float = 0.08f, verticalPadRatio: Float = 0.10f): Bitmap? {
        val padX = (box.height * horizontalPadRatio).roundToInt().coerceIn(2, 16)
        val padY = (box.height * verticalPadRatio).roundToInt().coerceIn(2, 12)
        val left = (box.left - padX).coerceIn(0, bitmap.width - 1)
        val top = (box.top - padY).coerceIn(0, bitmap.height - 1)
        val right = (box.right + padX).coerceIn(left + 1, bitmap.width)
        val bottom = (box.bottom + padY).coerceIn(top + 1, bitmap.height)
        val w = right - left
        val h = bottom - top
        if (w < 4 || h < 4) return null
        return runCatching { Bitmap.createBitmap(bitmap, left, top, w, h) }.getOrNull()
    }

    fun close() {
        synchronized(lock) {
            runCatching { detSession?.close() }
            runCatching { recSession?.close() }
            detSession = null
            recSession = null
        }
    }

    companion object {
        private const val ASSET_DIR = "ocr"
        private const val DET_MODEL_NAME = "ppocrv5_mobile_det.onnx"
        private const val REC_MODEL_NAME = "en_ppocrv5_mobile_rec.onnx"
        private const val DICT_NAME = "en_ppocrv5_dict.txt"

        private const val DET_MAX_SIDE = 960
        private const val DET_MEAN_0 = 0.485f
        private const val DET_MEAN_1 = 0.456f
        private const val DET_MEAN_2 = 0.406f
        private const val DET_STD_0 = 0.229f
        private const val DET_STD_1 = 0.224f
        private const val DET_STD_2 = 0.225f

        private const val REC_HEIGHT = 48
        private const val REC_MIN_WIDTH = 32
        private const val REC_MAX_WIDTH = 1600
    }
}
