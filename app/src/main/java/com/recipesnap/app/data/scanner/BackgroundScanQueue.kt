package com.recipesnap.app.data.scanner

import android.net.Uri
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.gemini.RecipeScanner
import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.local.ApiKeyStore
import com.recipesnap.app.data.local.ImageStorage
import com.recipesnap.app.data.local.NormalizedCropRect
import com.recipesnap.app.data.local.PreparedScanMedia
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class BackgroundScanQueueState(
    val pendingCount: Int = 0,
    val processingCount: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val totalInBatch: Int = 0,
    val lastSavedTitle: String? = null,
    val lastErrorMessage: String? = null,
) {
    val activeCount: Int
        get() = pendingCount + processingCount

    val finishedCount: Int
        get() = completedCount + failedCount

    val isWorking: Boolean
        get() = activeCount > 0

    val hasBannerContent: Boolean
        get() = isWorking || failedCount > 0

    val progressFraction: Float
        get() = if (totalInBatch <= 0) {
            0f
        } else {
            (finishedCount.toFloat() / totalInBatch.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Application-scoped background recipe scanner queue.
 * Processes up to [maxConcurrency] scanned pages at a time (default 2) while the user
 * keeps flipping through a cookbook, saving each completed recipe straight to Unorganized.
 */
class BackgroundScanQueue(
    private val prepareImage: suspend (Uri, NormalizedCropRect?) -> PreparedScanMedia.Image,
    private val deleteImageFile: (String?) -> Unit,
    private val scanner: RecipeScanner,
    private val repository: RecipeRepository,
    private val getApiSettings: () -> Pair<String, String>,
    maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val autoResetDelayMs: Long = 3_500L,
) {
    constructor(
        imageStorage: ImageStorage,
        scanner: RecipeScanner,
        repository: RecipeRepository,
        apiKeyStore: ApiKeyStore,
        maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    ) : this(
        prepareImage = { uri, cropRect -> imageStorage.prepareScanImage(uri, cropRect = cropRect) },
        deleteImageFile = { path -> imageStorage.deleteImageFile(path) },
        scanner = scanner,
        repository = repository,
        getApiSettings = {
            val s = apiKeyStore.settings.value
            s.effectiveApiKey to s.model
        },
        maxConcurrency = maxConcurrency,
    )

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val semaphore = Semaphore(permits = maxConcurrency.coerceAtLeast(1))

    private val _state = MutableStateFlow(BackgroundScanQueueState())
    val state: StateFlow<BackgroundScanQueueState> = _state.asStateFlow()

    private var resetJob: Job? = null

    fun enqueueCapturedFile(
        file: File,
        preferHandwriting: Boolean = false,
        cropRect: NormalizedCropRect? = null,
    ) {
        enqueueImageUri(
            uri = Uri.fromFile(file),
            deleteSourceTempFile = file,
            preferHandwriting = preferHandwriting,
            cropRect = cropRect,
        )
    }

    fun enqueueImageUris(uris: List<Uri>, preferHandwriting: Boolean = false) {
        uris.forEach { uri ->
            enqueueImageUri(uri, deleteSourceTempFile = null, preferHandwriting = preferHandwriting)
        }
    }

    fun enqueueImageUri(
        uri: Uri,
        deleteSourceTempFile: File? = null,
        preferHandwriting: Boolean = false,
        cropRect: NormalizedCropRect? = null,
    ) {
        enqueueJob(
            deleteSourceTempFile = deleteSourceTempFile,
            preferHandwriting = preferHandwriting,
            prepare = { prepareImage(uri, cropRect) },
        )
    }

    internal fun enqueueJob(
        deleteSourceTempFile: File? = null,
        preferHandwriting: Boolean = false,
        prepare: suspend () -> PreparedScanMedia.Image,
    ) {
        resetJob?.cancel()
        resetJob = null

        _state.update { current ->
            val freshBatch = !current.isWorking && current.failedCount == 0
            if (freshBatch) {
                BackgroundScanQueueState(
                    pendingCount = 1,
                    processingCount = 0,
                    completedCount = 0,
                    failedCount = 0,
                    totalInBatch = 1,
                    lastSavedTitle = null,
                    lastErrorMessage = null,
                )
            } else {
                current.copy(
                    pendingCount = current.pendingCount + 1,
                    totalInBatch = current.totalInBatch + 1,
                )
            }
        }

        scope.launch {
            semaphore.withPermit {
                _state.update {
                    it.copy(
                        pendingCount = (it.pendingCount - 1).coerceAtLeast(0),
                        processingCount = it.processingCount + 1,
                    )
                }

                var persistedPath: String? = null
                var savedTitle: String? = null
                var failureMsg: String? = null

                try {
                    val prepared = prepare()
                    persistedPath = prepared.persistedFilePath
                    val (apiKey, model) = getApiSettings()
                    val result = runCatching {
                        scanner.scanRecipeImageWithOptions(
                            base64Image = prepared.base64Jpeg,
                            mimeType = prepared.mimeType,
                            apiKey = apiKey,
                            model = model,
                            sourceImagePath = prepared.persistedFilePath,
                            preferHandwriting = preferHandwriting,
                        )
                    }.getOrElse { err ->
                        ScanResult.Error(err.localizedMessage ?: "Couldn't read that recipe.")
                    }

                    when (result) {
                        is ScanResult.Success -> {
                            val recipe = result.draft.copy(
                                category = "",
                                sourceImagePath = result.draft.sourceImagePath ?: persistedPath,
                            ).toRecipe()
                            val savedId = repository.saveRecipe(recipe)
                            if (savedId > 0L) {
                                savedTitle = recipe.title
                            } else {
                                deleteImageFile(persistedPath)
                                failureMsg = "Couldn't save scanned recipe."
                            }
                        }

                        is ScanResult.MultipleSuccess -> {
                            var count = 0
                            for (draft in result.batch.drafts) {
                                val recipe = draft.copy(
                                    category = "",
                                    sourceImagePath = if (count == 0) persistedPath else null,
                                ).toRecipe()
                                if (repository.saveRecipe(recipe) > 0L) {
                                    savedTitle = recipe.title
                                    count++
                                }
                            }
                            if (count == 0) {
                                deleteImageFile(persistedPath)
                                failureMsg = "Couldn't find a recipe on that page."
                            }
                        }

                        is ScanResult.NotARecipe -> {
                            deleteImageFile(persistedPath)
                            failureMsg = result.reason
                        }

                        is ScanResult.Error -> {
                            deleteImageFile(persistedPath)
                            failureMsg = result.message
                        }
                    }
                } catch (t: Throwable) {
                    deleteImageFile(persistedPath)
                    failureMsg = t.localizedMessage ?: "Couldn't process that photo."
                } finally {
                    runCatching { deleteSourceTempFile?.delete() }
                    _state.update { current ->
                        current.copy(
                            processingCount = (current.processingCount - 1).coerceAtLeast(0),
                            completedCount = if (savedTitle != null) current.completedCount + 1 else current.completedCount,
                            failedCount = if (savedTitle == null) current.failedCount + 1 else current.failedCount,
                            lastSavedTitle = savedTitle ?: current.lastSavedTitle,
                            lastErrorMessage = failureMsg ?: current.lastErrorMessage,
                        )
                    }
                    scheduleAutoResetIfIdle()
                }
            }
        }
    }

    fun dismissStatus() {
        resetJob?.cancel()
        _state.update { current ->
            if (current.isWorking) {
                current.copy(failedCount = 0, lastErrorMessage = null)
            } else {
                BackgroundScanQueueState()
            }
        }
    }

    private fun scheduleAutoResetIfIdle() {
        val snap = _state.value
        if (snap.isWorking || snap.failedCount > 0 || autoResetDelayMs <= 0L) return
        resetJob?.cancel()
        resetJob = scope.launch {
            delay(autoResetDelayMs)
            _state.update { current ->
                if (!current.isWorking && current.failedCount == 0) {
                    BackgroundScanQueueState()
                } else {
                    current
                }
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENCY = 2
    }
}
