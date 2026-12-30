package com.recipesnap.app.data.scanner.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * On-device Microsoft TrOCR Small Handwritten engine (MIT license) running via ONNX Runtime.
 * Operates on single text-line crops detected by PaddleOCR / ML Kit and decodes cursive &
 * messy handwriting completely offline once the optional Handwriting Pack is installed.
 */
class TrOcrHandwritingEngine(
    private val packManager: HandwritingPackManager,
) {
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    @Volatile
    private var encoderSession: OrtSession? = null

    @Volatile
    private var decoderSession: OrtSession? = null

    @Volatile
    private var tokenizer: TrOcrTokenizer? = null

    private val lock = Any()

    fun isReady(): Boolean = packManager.isInstalled()

    private fun ensureLoaded(): Boolean {
        if (!packManager.isInstalled()) {
            close()
            return false
        }
        if (encoderSession != null && decoderSession != null && tokenizer != null) return true
        synchronized(lock) {
            if (encoderSession != null && decoderSession != null && tokenizer != null) return true
            val files = packManager.getPackFilesOrNull() ?: return false
            return runCatching {
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(threads)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                val loadedTokenizer = TrOcrTokenizer.fromTokenizerJson(
                    files.tokenizerFile.readText(Charsets.UTF_8)
                )
                val enc = env.createSession(files.encoderFile.absolutePath, opts)
                val dec = env.createSession(files.decoderFile.absolutePath, opts)
                tokenizer = loadedTokenizer
                encoderSession = enc
                decoderSession = dec
                true
            }.getOrElse {
                close()
                false
            }
        }
    }

    /**
     * Transcribes a single cropped handwritten text line using TrOCR greedy decoding.
     */
    fun recognizeLine(crop: Bitmap, maxNewTokens: Int = DEFAULT_MAX_TOKENS): String {
        if (!ensureLoaded()) return ""
        val enc = encoderSession ?: return ""
        val dec = decoderSession ?: return ""
        val tok = tokenizer ?: return ""

        val resized = Bitmap.createScaledBitmap(crop, INPUT_SIZE, INPUT_SIZE, true)
        return try {
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            resized.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

            val planeSize = INPUT_SIZE * INPUT_SIZE
            val pixelValues = FloatArray(3 * planeSize)
            // TrOCR DeiTFeatureExtractor expects RGB normalized with mean=0.5, std=0.5
            for (i in 0 until planeSize) {
                val px = pixels[i]
                val r = ((px shr 16) and 0xFF) / 255f
                val g = ((px shr 8) and 0xFF) / 255f
                val b = (px and 0xFF) / 255f
                pixelValues[i] = (r - 0.5f) / 0.5f
                pixelValues[planeSize + i] = (g - 0.5f) / 0.5f
                pixelValues[2 * planeSize + i] = (b - 0.5f) / 0.5f
            }

            val encShape = longArrayOf(1L, 3L, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
            val encOutputData: FloatArray
            val encOutputShape: LongArray

            OnnxTensor.createTensor(env, FloatBuffer.wrap(pixelValues), encShape).use { pixelTensor ->
                enc.run(
                    mapOf("pixel_values" to pixelTensor),
                    setOf("last_hidden_state"),
                ).use { encResults ->
                    val hiddenTensor = encResults["last_hidden_state"].orElse(null) as? OnnxTensor
                        ?: return ""
                    encOutputShape = hiddenTensor.info.shape
                    val buf = hiddenTensor.floatBuffer ?: return ""
                    encOutputData = FloatArray(buf.remaining())
                    buf.get(encOutputData)
                }
            }

            val generated = mutableListOf(TrOcrTokenizer.DECODER_START_TOKEN_ID)
            var repeatCount = 0
            var lastToken = -1

            OnnxTensor.createTensor(env, FloatBuffer.wrap(encOutputData), encOutputShape).use { hiddenTensor ->
                for (step in 0 until maxNewTokens) {
                    val seqLen = generated.size
                    val inputIds = LongArray(seqLen) { generated[it].toLong() }
                    val idsShape = longArrayOf(1L, seqLen.toLong())

                    val nextId = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), idsShape).use { idsTensor ->
                        dec.run(
                            mapOf(
                                "input_ids" to idsTensor,
                                "encoder_hidden_states" to hiddenTensor,
                            ),
                            setOf("logits"),
                        ).use { decResults ->
                            val logitsTensor = decResults["logits"].orElse(null) as? OnnxTensor
                                ?: return@use TrOcrTokenizer.EOS_TOKEN_ID
                            val logitsShape = logitsTensor.info.shape
                            if (logitsShape.size < 3) return@use TrOcrTokenizer.EOS_TOKEN_ID
                            val vocabDim = logitsShape[2].toInt()
                            val lastStepOffset = (seqLen - 1) * vocabDim
                            val buf = logitsTensor.floatBuffer ?: return@use TrOcrTokenizer.EOS_TOKEN_ID
                            if (buf.remaining() < lastStepOffset + vocabDim) {
                                return@use TrOcrTokenizer.EOS_TOKEN_ID
                            }
                            buf.position(lastStepOffset)
                            var bestIdx = 0
                            var bestVal = Float.NEGATIVE_INFINITY
                            for (v in 0 until vocabDim) {
                                val score = buf.get()
                                if (score > bestVal) {
                                    bestVal = score
                                    bestIdx = v
                                }
                            }
                            bestIdx
                        }
                    }

                    if (nextId == TrOcrTokenizer.EOS_TOKEN_ID) break
                    if (nextId == lastToken) {
                        repeatCount++
                        if (repeatCount >= MAX_CONSECUTIVE_REPEATS) break
                    } else {
                        lastToken = nextId
                        repeatCount = 0
                    }
                    generated.add(nextId)
                }
            }

            tok.decode(generated.drop(1))
        } catch (_: Throwable) {
            ""
        } finally {
            resized.recycle()
        }
    }

    fun close() {
        synchronized(lock) {
            runCatching { encoderSession?.close() }
            runCatching { decoderSession?.close() }
            encoderSession = null
            decoderSession = null
            tokenizer = null
        }
    }

    companion object {
        private const val INPUT_SIZE = 384
        private const val DEFAULT_MAX_TOKENS = 40
        private const val MAX_CONSECUTIVE_REPEATS = 5
    }
}
