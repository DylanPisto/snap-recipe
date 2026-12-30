package com.recipesnap.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.Xml
import com.google.android.gms.tasks.Task
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.recipesnap.app.data.gemini.GeminiRecipeScanner
import com.recipesnap.app.data.gemini.ImagePageInput
import com.recipesnap.app.data.gemini.RecipeScanner
import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.scanner.ocr.HandwritingPackManager
import com.recipesnap.app.data.scanner.ocr.HandwritingPackStatus
import com.recipesnap.app.data.scanner.ocr.HybridRecipeOcrEngine
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

sealed interface OnDeviceAiStatus {
    data object Checking : OnDeviceAiStatus
    data object GeminiNanoReady : OnDeviceAiStatus
    data object GeminiNanoDownloadable : OnDeviceAiStatus
    data class GeminiNanoDownloading(val progressPercent: Int?) : OnDeviceAiStatus
    data object SmartOfflineReady : OnDeviceAiStatus
}

class OnDeviceRecipeScanner(
    context: Context,
    private val cloudScanner: GeminiRecipeScanner = GeminiRecipeScanner(),
    val handwritingPackManager: HandwritingPackManager = HandwritingPackManager(context),
) : RecipeScanner {

    private val appContext: Context = context.applicationContext
    private val hybridOcr: HybridRecipeOcrEngine = HybridRecipeOcrEngine(appContext, handwritingPackManager)
    private val _aiStatus = MutableStateFlow<OnDeviceAiStatus>(OnDeviceAiStatus.Checking)
    val aiStatus: StateFlow<OnDeviceAiStatus> = _aiStatus.asStateFlow()

    val handwritingPackStatus: StateFlow<HandwritingPackStatus> = handwritingPackManager.status

    fun isPaddleOcrAvailable(): Boolean = hybridOcr.isPaddleOcrAvailable()

    fun isHandwritingPackReady(): Boolean = hybridOcr.isHandwritingPackReady()

    fun refreshHandwritingPackStatus(): HandwritingPackStatus = handwritingPackManager.refreshStatus()

    suspend fun downloadHandwritingPack(): HandwritingPackStatus = handwritingPackManager.downloadPack()

    suspend fun removeHandwritingPack(): HandwritingPackStatus {
        hybridOcr.close()
        return handwritingPackManager.removePack()
    }

    suspend fun refreshOnDeviceStatus(): OnDeviceAiStatus = withContext(Dispatchers.IO) {
        handwritingPackManager.refreshStatus()
        val status = runCatching {
            val client = Generation.getClient()
            try {
                when (client.checkStatus()) {
                    FeatureStatus.DOWNLOADABLE -> OnDeviceAiStatus.GeminiNanoDownloadable
                    FeatureStatus.DOWNLOADING -> OnDeviceAiStatus.GeminiNanoDownloading(null)
                    FeatureStatus.AVAILABLE -> OnDeviceAiStatus.GeminiNanoReady
                    else -> OnDeviceAiStatus.SmartOfflineReady
                }
            } finally {
                runCatching { client.close() }
            }
        }.getOrElse { OnDeviceAiStatus.SmartOfflineReady }
        _aiStatus.value = status
        status
    }

    suspend fun downloadGeminiNanoIfSupported(): OnDeviceAiStatus = withContext(Dispatchers.IO) {
        _aiStatus.value = OnDeviceAiStatus.GeminiNanoDownloading(0)
        val finalStatus = runCatching {
            val client = Generation.getClient()
            try {
                var totalBytes = 0L
                var completed = false
                client.download().collect { status ->
                    when (status) {
                        is DownloadStatus.DownloadStarted -> {
                            totalBytes = status.bytesToDownload
                            _aiStatus.value = OnDeviceAiStatus.GeminiNanoDownloading(0)
                        }
                        is DownloadStatus.DownloadProgress -> {
                            val pct = if (totalBytes > 0L) {
                                ((status.totalBytesDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                            } else {
                                null
                            }
                            _aiStatus.value = OnDeviceAiStatus.GeminiNanoDownloading(pct)
                        }
                        is DownloadStatus.DownloadCompleted -> {
                            completed = true
                        }
                        is DownloadStatus.DownloadFailed -> {
                            completed = false
                        }
                    }
                }
                if (completed) {
                    OnDeviceAiStatus.GeminiNanoReady
                } else {
                    refreshOnDeviceStatus()
                }
            } finally {
                runCatching { client.close() }
            }
        }.getOrElse { OnDeviceAiStatus.SmartOfflineReady }
        _aiStatus.value = finalStatus
        finalStatus
    }

    override suspend fun scanRecipeImage(
        base64Image: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceImagePath: String?
    ): ScanResult = scanRecipeImageWithOptions(
        base64Image = base64Image,
        mimeType = mimeType,
        apiKey = apiKey,
        model = model,
        sourceImagePath = sourceImagePath,
        preferHandwriting = false,
    )

    override suspend fun scanRecipeImageWithOptions(
        base64Image: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceImagePath: String?,
        preferHandwriting: Boolean,
    ): ScanResult = withContext(Dispatchers.IO) {
        if (apiKey.isNotBlank()) {
            val cloudResult = cloudScanner.scanRecipeImage(
                base64Image = base64Image,
                mimeType = mimeType,
                apiKey = apiKey,
                model = model,
                sourceImagePath = sourceImagePath
            )
            if (cloudResult !is ScanResult.Error) {
                return@withContext ScannedTextNormalizer.normalizeScanResult(cloudResult)
            }
        }

        val bitmap = decodeBitmap(sourceImagePath, base64Image)
            ?: return@withContext ScanResult.Error("Couldn't read that photo. Please try picking it again.")

        try {
            // Fast path (~100-300 ms): try ML Kit + instant OfflineRecipeParser first on clear printed pages.
            // Only escalate to PaddleOCR v5 + TrOCR + Gemini Nano when ML Kit misses text or handwriting needs boost.
            if (!preferHandwriting) {
                val quickMlText = runCatching { runOnDeviceOcr(bitmap) }.getOrNull().orEmpty()
                if (quickMlText.length >= 40) {
                    val quickParsed = OfflineRecipeParser.parse(quickMlText, sourceImagePath)
                    if (quickParsed is ScanResult.Success &&
                        (quickParsed.draft.ingredients.size >= 2 ||
                            (quickParsed.draft.ingredients.isNotEmpty() && quickParsed.draft.steps.isNotEmpty()))
                    ) {
                        return@withContext quickParsed
                    }
                }
            }

            // Stage 2: Dedicated offline hybrid OCR (PaddleOCR v5 + optional TrOCR) for handwriting,
            // faint ink, or multi-column cookbook layouts.
            val ocrResult = runCatching {
                hybridOcr.recognizeBitmap(
                    bitmap = bitmap,
                    preferHandwriting = preferHandwriting,
                )
            }.getOrNull()
            val ocrText = ocrResult?.text?.takeIf { it.isNotBlank() } ?: runHandwritingAwareOcr(bitmap)

            if (ocrText.isNotBlank()) {
                // Instant OfflineRecipeParser (<5 ms) first — avoid 8-15s Gemini Nano wait whenever possible
                val offlineResult = OfflineRecipeParser.parse(ocrText, sourceImagePath)
                if (offlineResult is ScanResult.Success) {
                    return@withContext offlineResult
                }

                // Only invoke Gemini Nano when OfflineRecipeParser couldn't structure the text
                val nanoTextResult = tryGeminiNanoForText(ocrText, sourceImagePath)
                if (nanoTextResult is ScanResult.Success) {
                    return@withContext ScannedTextNormalizer.normalizeScanResult(nanoTextResult)
                }
            }

            // Final fallback: let multimodal Gemini Nano inspect the photo directly if OCR was sparse
            val nanoImageResult = tryGeminiNanoForImage(bitmap, ocrText, sourceImagePath)
            if (nanoImageResult is ScanResult.Success) {
                return@withContext ScannedTextNormalizer.normalizeScanResult(nanoImageResult)
            }

            if (ocrText.isBlank()) {
                return@withContext nanoImageResult ?: ScanResult.NotARecipe(
                    "Couldn't read any recipe text from that photo. Try moving closer or improving lighting."
                )
            }

            nanoImageResult?.let { ScannedTextNormalizer.normalizeScanResult(it) }
                ?: OfflineRecipeParser.parse(ocrText, sourceImagePath)
        } finally {
            bitmap.recycle()
        }
    }

    override suspend fun scanRecipeImages(
        pages: List<ImagePageInput>,
        apiKey: String,
        model: String,
        preferHandwriting: Boolean,
    ): ScanResult = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) {
            return@withContext ScanResult.Error("No scanned pages were found.")
        }
        if (pages.size == 1) {
            val page = pages.first()
            return@withContext scanRecipeImageWithOptions(
                base64Image = page.base64Image,
                mimeType = page.mimeType,
                apiKey = apiKey,
                model = model,
                sourceImagePath = page.sourceImagePath,
                preferHandwriting = preferHandwriting,
            )
        }

        val pageTexts = mutableListOf<String>()
        for (page in pages) {
            val bitmap = decodeBitmap(page.sourceImagePath, page.base64Image) ?: continue
            try {
                val res = runCatching {
                    hybridOcr.recognizeBitmap(
                        bitmap = bitmap,
                        preferHandwriting = preferHandwriting,
                    )
                }.getOrNull()
                val text = (res?.text?.takeIf { it.isNotBlank() } ?: runHandwritingAwareOcr(bitmap)).trim()
                if (text.isNotEmpty()) {
                    pageTexts.add(text)
                }
            } finally {
                bitmap.recycle()
            }
        }

        val combinedText = pageTexts.joinToString("\n\n").trim()
        if (combinedText.isBlank()) {
            return@withContext ScanResult.NotARecipe(
                "Couldn't read recipe text from those scanned pages. Try brighter lighting or download the Handwriting Pack in Settings."
            )
        }

        val coverPath = pages.first().sourceImagePath

        // Check if multiple pages contain 2+ distinct recipes
        val batch = MultiRecipeDocumentParser.parsePlainText(
            rawText = combinedText,
            sourceLabel = "${pages.size} scanned pages",
        )
        if (batch.drafts.size >= 2) {
            return@withContext ScanResult.MultipleSuccess(batch)
        }

        if (apiKey.isNotBlank()) {
            val cloudResult = cloudScanner.scanRecipeText(
                textContent = combinedText,
                apiKey = apiKey,
                model = model,
                sourceLabel = "${pages.size} scanned pages",
            )
            if (cloudResult is ScanResult.Success) {
                return@withContext ScanResult.Success(cloudResult.draft.copy(sourceImagePath = coverPath))
            }
        }

        val nanoResult = tryGeminiNanoForText(combinedText, sourceImagePath = coverPath)
        if (nanoResult is ScanResult.Success) {
            return@withContext nanoResult
        }

        OfflineRecipeParser.parse(combinedText, sourceImagePath = coverPath)
    }

    override suspend fun scanRecipeDocument(
        base64Document: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceLabel: String
    ): ScanResult = withContext(Dispatchers.IO) {
        val bytes = runCatching { Base64.decode(base64Document, Base64.DEFAULT) }.getOrNull()
            ?: return@withContext ScanResult.Error("Couldn't read that document.")

        val isDocx = mimeType.contains("wordprocessingml", ignoreCase = true) ||
            mimeType.endsWith("docx", ignoreCase = true)
        val isPdf = mimeType.contains("pdf", ignoreCase = true)

        // Check for structured multi-recipe documents first so single-recipe AI never mashes
        // or truncates a multi-recipe compendium.
        val structuredBlocks = when {
            isDocx -> DocxStructuredExtractor.extractBlocksFromDocx(bytes)
            isPdf -> DocxStructuredExtractor.extractBlocksFromText(extractTextFromPdfWithOcr(bytes))
            else -> DocxStructuredExtractor.extractBlocksFromText(String(bytes, Charsets.UTF_8))
        }

        if (structuredBlocks.isNotEmpty()) {
            val batch = MultiRecipeDocumentParser.parseStructuredBlocks(
                blocks = structuredBlocks,
                sourceLabel = sourceLabel
            )
            if (batch.drafts.size >= 2) {
                return@withContext ScanResult.MultipleSuccess(batch)
            }
        }

        if (apiKey.isNotBlank()) {
            val cloudResult = cloudScanner.scanRecipeDocument(
                base64Document = base64Document,
                mimeType = mimeType,
                apiKey = apiKey,
                model = model,
                sourceLabel = sourceLabel
            )
            if (cloudResult !is ScanResult.Error) {
                return@withContext cloudResult
            }
        }

        val extractedText = DocxStructuredExtractor.toPlainText(structuredBlocks).trim()
        if (extractedText.isBlank()) {
            return@withContext ScanResult.NotARecipe(
                "Couldn't extract readable recipe text from that document. Try a PDF, DOCX, TXT, or photo."
            )
        }

        val nanoResult = tryGeminiNanoForText(extractedText, sourceImagePath = null)
        if (nanoResult is ScanResult.Success) {
            return@withContext nanoResult
        }

        val offlineResult = OfflineRecipeParser.parse(extractedText, sourceImagePath = null)
        if (offlineResult is ScanResult.Success || nanoResult == null) {
            offlineResult
        } else {
            nanoResult
        }
    }

    override suspend fun scanRecipeText(
        textContent: String,
        apiKey: String,
        model: String,
        sourceLabel: String
    ): ScanResult = withContext(Dispatchers.IO) {
        val batch = MultiRecipeDocumentParser.parsePlainText(
            rawText = textContent,
            sourceLabel = sourceLabel
        )
        if (batch.drafts.size >= 2) {
            return@withContext ScanResult.MultipleSuccess(batch)
        }

        if (apiKey.isNotBlank()) {
            val cloudResult = cloudScanner.scanRecipeText(
                textContent = textContent,
                apiKey = apiKey,
                model = model,
                sourceLabel = sourceLabel
            )
            if (cloudResult !is ScanResult.Error) {
                return@withContext cloudResult
            }
        }

        val nanoResult = tryGeminiNanoForText(textContent, sourceImagePath = null)
        if (nanoResult is ScanResult.Success) {
            return@withContext nanoResult
        }

        val offlineResult = OfflineRecipeParser.parse(textContent, sourceImagePath = null)
        if (offlineResult is ScanResult.Success || nanoResult == null) {
            offlineResult
        } else {
            nanoResult
        }
    }

    private suspend fun tryGeminiNanoForImage(
        bitmap: Bitmap,
        ocrHint: String,
        sourceImagePath: String?
    ): ScanResult? {
        return runCatching {
            val client = Generation.getClient()
            try {
                if (client.checkStatus() != FeatureStatus.AVAILABLE) {
                    return null
                }
                _aiStatus.value = OnDeviceAiStatus.GeminiNanoReady
                val prompt = buildString {
                    appendLine(NANO_JSON_PROMPT)
                    if (ocrHint.isNotBlank()) {
                        appendLine()
                        appendLine("Detected text from the photo:")
                        appendLine(ocrHint.take(MAX_NANO_INPUT_CHARS))
                    }
                }
                val request = generateContentRequest(ImagePart(bitmap), TextPart(prompt)) {
                    temperature = 0.1f
                    maxOutputTokens = 1024
                }
                val response = client.generateContent(request)
                val rawOutput = response.candidates.firstOrNull()?.text?.trim().orEmpty()
                parseNanoResponse(rawOutput, sourceImagePath)
            } finally {
                runCatching { client.close() }
            }
        }.getOrNull()
    }

    private suspend fun tryGeminiNanoForText(
        textContent: String,
        sourceImagePath: String?
    ): ScanResult? {
        return runCatching {
            val client = Generation.getClient()
            try {
                if (client.checkStatus() != FeatureStatus.AVAILABLE) {
                    return null
                }
                _aiStatus.value = OnDeviceAiStatus.GeminiNanoReady
                val prompt = buildString {
                    appendLine(NANO_JSON_PROMPT)
                    appendLine()
                    appendLine("Recipe text:")
                    appendLine(textContent.take(MAX_NANO_INPUT_CHARS))
                }
                val request = generateContentRequest(TextPart(prompt)) {
                    temperature = 0.1f
                    maxOutputTokens = 1024
                }
                val response = client.generateContent(request)
                val rawOutput = response.candidates.firstOrNull()?.text?.trim().orEmpty()
                parseNanoResponse(rawOutput, sourceImagePath)
            } finally {
                runCatching { client.close() }
            }
        }.getOrNull()
    }

    private fun parseNanoResponse(rawText: String, sourceImagePath: String?): ScanResult? {
        if (rawText.isBlank()) return null
        val jsonStart = rawText.indexOf('{')
        val jsonEnd = rawText.lastIndexOf('}')
        if (jsonStart < 0 || jsonEnd <= jsonStart) return null
        val candidateJson = rawText.substring(jsonStart, jsonEnd + 1)
        return when (val parsed = cloudScanner.parseRecipePayload(candidateJson, sourceImagePath)) {
            is ScanResult.Success -> {
                if (parsed.draft.ingredients.isEmpty() && parsed.draft.steps.isEmpty()) {
                    null
                } else {
                    parsed
                }
            }
            is ScanResult.MultipleSuccess -> parsed
            is ScanResult.NotARecipe -> parsed
            is ScanResult.Error -> null
        }
    }

    private fun decodeBitmap(sourceImagePath: String?, base64Image: String): Bitmap? {
        if (!sourceImagePath.isNullOrBlank()) {
            val file = File(sourceImagePath)
            if (file.exists()) {
                BitmapFactory.decodeFile(file.absolutePath)?.let { return it }
            }
        }
        return runCatching {
            val bytes = Base64.decode(base64Image, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    private suspend fun runHandwritingAwareOcr(bitmap: Bitmap): String {
        val standardText = runOnDeviceOcr(bitmap)
        val enhancedBitmap = createHandwritingEnhancedBitmap(bitmap)
        val enhancedText = try {
            runOnDeviceOcr(enhancedBitmap)
        } finally {
            enhancedBitmap.recycle()
        }
        if (standardText.isBlank()) return enhancedText
        if (enhancedText.isBlank()) return standardText
        return if (scoreOcrCandidate(enhancedText) > scoreOcrCandidate(standardText)) {
            enhancedText
        } else {
            standardText
        }
    }

    private fun createHandwritingEnhancedBitmap(source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val grayscale = ColorMatrix().apply {
            setSaturation(0f)
        }
        val contrast = 1.65f
        val translate = ((-0.5f * contrast + 0.5f) * 255f) + 14f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayscale.postConcat(contrastMatrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayscale)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    private fun scoreOcrCandidate(text: String): Int {
        val lines = text.lines().map { it.trim() }.filter { it.length >= 2 }
        if (lines.isEmpty()) return 0
        val alphaNumChars = text.count { it.isLetterOrDigit() }
        val quantityLines = lines.count { Regex("""\d""").containsMatchIn(it) }
        return (lines.size * 8) + alphaNumChars + (quantityLines * 14)
    }

    private suspend fun runOnDeviceOcr(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val visionText = recognizer.process(InputImage.fromBitmap(bitmap, 0)).awaitResult()
            visionText.textBlocks
                .flatMap { it.lines }
                .sortedWith(
                    compareBy<com.google.mlkit.vision.text.Text.Line> { it.boundingBox?.top ?: 0 }
                        .thenBy { it.boundingBox?.left ?: 0 }
                )
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
        } catch (_: Exception) {
            ""
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private suspend fun extractTextFromPdfWithOcr(pdfBytes: ByteArray): String {
        val tempFile = File.createTempFile("recipe_scan_", ".pdf", appContext.cacheDir)
        return try {
            tempFile.writeBytes(pdfBytes)
            runCatching {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val pageTexts = mutableListOf<String>()
                        val pageLimit = minOf(renderer.pageCount, MAX_PDF_PAGES)
                        for (i in 0 until pageLimit) {
                            renderer.openPage(i).use { page ->
                                val scale = 2
                                val width = (page.width * scale).coerceAtLeast(1)
                                val height = (page.height * scale).coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                try {
                                    Canvas(bitmap).drawColor(Color.WHITE)
                                    page.render(
                                        bitmap,
                                        null,
                                        null,
                                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                    )
                                    val text = hybridOcr.recognizeBitmap(bitmap)
                                        .text
                                        .ifBlank { runOnDeviceOcr(bitmap) }
                                    if (text.isNotBlank()) {
                                        pageTexts.add(text)
                                    }
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                        }
                        pageTexts.joinToString("\n\n")
                    }
                }
            }.getOrDefault("")
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun extractTextFromDocx(docxBytes: ByteArray): String {
        return runCatching {
            ZipInputStream(ByteArrayInputStream(docxBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        return@use parseWordXmlParagraphs(zis.readBytes())
                    }
                    entry = zis.nextEntry
                }
                ""
            }
        }.getOrDefault("")
    }

    private fun parseWordXmlParagraphs(xmlBytes: ByteArray): String {
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "t" -> {
                            val text = parser.nextText()
                            if (text.isNotEmpty()) {
                                current.append(text)
                            }
                        }
                        "br" -> current.append('\n')
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "p") {
                        val line = current.toString().trim()
                        if (line.isNotEmpty()) {
                            paragraphs.add(line)
                        }
                        current.clear()
                    }
                }
            }
            eventType = parser.next()
        }
        return paragraphs.joinToString("\n")
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) {
                cont.resume(result)
            }
        }
        addOnFailureListener { err ->
            if (cont.isActive) {
                cont.resumeWithException(err)
            }
        }
        addOnCanceledListener {
            if (cont.isActive) {
                cont.cancel()
            }
        }
    }

    companion object {
        private const val MAX_NANO_INPUT_CHARS = 5500
        private const val MAX_PDF_PAGES = 12
        private const val NANO_JSON_PROMPT =
            "Extract this recipe (including handwritten notes, cursive, recipe cards, or printed text) and reply ONLY with a valid JSON object matching:\n{\"is_recipe\":true,\"rejection_reason\":\"\",\"title\":\"\",\"category\":\"\",\"ingredients\":[{\"quantity\":\"\",\"name\":\"\"}],\"steps\":[],\"notes\":\"\"}\nRules: carefully transcribe any handwritten text directly from the photo. Separate numeric amounts+units into `quantity` (e.g. '250 g', '1 1/2 cups') and the ingredient into `name`. Do not number step strings. A method is OPTIONAL: if only ingredients or ratios are listed with no method, still set is_recipe to true and return \"steps\":[]. Pick a short category (Pastry, Dessert, Breakfast, Dinner, Pasta, Baking, Soup, Salads) or empty string. Only set is_recipe to false if there is no recipe or ingredient list at all."
    }
}
