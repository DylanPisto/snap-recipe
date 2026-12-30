package com.recipesnap.app.ui.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.gemini.ImagePageInput
import com.recipesnap.app.data.gemini.RecipeScanner
import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.local.ApiKeyStore
import com.recipesnap.app.data.local.ImageStorage
import com.recipesnap.app.data.local.PreparedScanMedia
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.scanner.BatchRecipeImport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ScanUiStatus {
    data object Idle : ScanUiStatus
    data class Scanning(
        val previewImagePath: String?,
        val sourceLabel: String?
    ) : ScanUiStatus

    data class SavedSuccess(
        val recipeId: Long,
        val recipeTitle: String,
        val previewImagePath: String?,
    ) : ScanUiStatus

    data class Warning(
        val message: String,
        val previewImagePath: String?
    ) : ScanUiStatus

    data class Error(
        val message: String,
        val previewImagePath: String?
    ) : ScanUiStatus
}

data class AutoSavedRecipeEvent(
    val recipeId: Long,
    val title: String,
)

data class ScanUiState(
    val status: ScanUiStatus = ScanUiStatus.Idle,
    val hasApiKey: Boolean = false,
    val modelName: String = ApiKeyStore.DEFAULT_MODEL,
    val preferHandwriting: Boolean = false,
    val lastScannedDraft: RecipeDraft? = null,
    val lastScannedBatch: BatchRecipeImport? = null,
    val lastAutoSavedRecipe: AutoSavedRecipeEvent? = null,
)

class ScanViewModel(
    private val imageStorage: ImageStorage,
    private val scanner: RecipeScanner,
    private val apiKeyStore: ApiKeyStore,
    private val repository: RecipeRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ScanUiState(
            hasApiKey = apiKeyStore.settings.value.hasApiKey,
            modelName = apiKeyStore.settings.value.model
        )
    )
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    private var lastSourceUris: List<Uri> = emptyList()
    private var lastPreferHandwriting: Boolean = false

    init {
        viewModelScope.launch {
            apiKeyStore.settings.collect { settings ->
                _uiState.update {
                    it.copy(
                        hasApiKey = settings.hasApiKey,
                        modelName = settings.model
                    )
                }
            }
        }
    }

    fun setPreferHandwriting(enabled: Boolean) {
        _uiState.update { it.copy(preferHandwriting = enabled) }
    }

    fun createTempCameraUri(): Uri = imageStorage.createTempCameraCaptureUri()

    fun scanUri(
        uri: Uri,
        initialSourceLabel: String? = null,
        preferHandwriting: Boolean = _uiState.value.preferHandwriting,
    ) {
        lastSourceUris = listOf(uri)
        lastPreferHandwriting = preferHandwriting
        val settings = apiKeyStore.settings.value
        viewModelScope.launch {
            _uiState.update {
                it.copy(status = ScanUiStatus.Scanning(previewImagePath = null, sourceLabel = initialSourceLabel))
            }

            val prepared = runCatching {
                imageStorage.prepareScanMedia(uri)
            }.getOrElse { error ->
                _uiState.update {
                    it.copy(
                        status = ScanUiStatus.Error(
                            message = error.localizedMessage ?: "Couldn't read that file. Please try again.",
                            previewImagePath = null
                        )
                    )
                }
                return@launch
            }

            val persistedImagePath = (prepared as? PreparedScanMedia.Image)?.persistedFilePath
            val label = when (prepared) {
                is PreparedScanMedia.Image -> initialSourceLabel ?: "recipe photo"
                is PreparedScanMedia.Document -> prepared.displayName
                is PreparedScanMedia.PlainText -> prepared.displayName
            }

            _uiState.update {
                it.copy(status = ScanUiStatus.Scanning(previewImagePath = persistedImagePath, sourceLabel = label))
            }

            val result = runCatching {
                when (prepared) {
                    is PreparedScanMedia.Image -> scanner.scanRecipeImageWithOptions(
                        base64Image = prepared.base64Jpeg,
                        mimeType = prepared.mimeType,
                        apiKey = settings.effectiveApiKey,
                        model = settings.model,
                        sourceImagePath = prepared.persistedFilePath,
                        preferHandwriting = preferHandwriting,
                    )

                    is PreparedScanMedia.Document -> scanner.scanRecipeDocument(
                        base64Document = prepared.base64Data,
                        mimeType = prepared.mimeType,
                        apiKey = settings.effectiveApiKey,
                        model = settings.model,
                        sourceLabel = prepared.displayName
                    )

                    is PreparedScanMedia.PlainText -> scanner.scanRecipeText(
                        textContent = prepared.textContent,
                        apiKey = settings.effectiveApiKey,
                        model = settings.model,
                        sourceLabel = prepared.displayName
                    )
                }
            }.getOrElse { error ->
                ScanResult.Error(error.localizedMessage ?: "Couldn't read that recipe. Please try again.")
            }

            handleScanResult(result, listOfNotNull(persistedImagePath), keepFirstImageOnSuccess = true)
        }
    }

    fun scanImageUris(
        uris: List<Uri>,
        sourceLabel: String? = null,
        preferHandwriting: Boolean = _uiState.value.preferHandwriting,
    ) {
        if (uris.isEmpty()) return

        lastSourceUris = uris
        lastPreferHandwriting = preferHandwriting
        val settings = apiKeyStore.settings.value
        val displayLabel = sourceLabel ?: if (uris.size == 1) "scanned page" else "${uris.size} scanned pages"

        viewModelScope.launch {
            _uiState.update {
                it.copy(status = ScanUiStatus.Scanning(previewImagePath = null, sourceLabel = displayLabel))
            }

            val preparedPages = mutableListOf<PreparedScanMedia.Image>()
            var lastError: Throwable? = null
            for (uri in uris) {
                val media = runCatching { imageStorage.prepareScanImage(uri) }
                    .onFailure { lastError = it }
                    .getOrNull()
                if (media != null) {
                    preparedPages.add(media)
                }
            }

            if (preparedPages.isEmpty()) {
                _uiState.update {
                    it.copy(
                        status = ScanUiStatus.Error(
                            message = lastError?.localizedMessage
                                ?: "Couldn't read the scanned pages. Please try again.",
                            previewImagePath = null,
                        )
                    )
                }
                return@launch
            }

            val persistedPaths = preparedPages.map { it.persistedFilePath }
            _uiState.update {
                it.copy(
                    status = ScanUiStatus.Scanning(
                        previewImagePath = persistedPaths.firstOrNull(),
                        sourceLabel = displayLabel,
                    )
                )
            }

            val result = runCatching {
                if (preparedPages.size == 1) {
                    val page = preparedPages.first()
                    scanner.scanRecipeImageWithOptions(
                        base64Image = page.base64Jpeg,
                        mimeType = page.mimeType,
                        apiKey = settings.effectiveApiKey,
                        model = settings.model,
                        sourceImagePath = page.persistedFilePath,
                        preferHandwriting = preferHandwriting,
                    )
                } else {
                    scanner.scanRecipeImages(
                        pages = preparedPages.map {
                            ImagePageInput(
                                base64Image = it.base64Jpeg,
                                mimeType = it.mimeType,
                                sourceImagePath = it.persistedFilePath,
                            )
                        },
                        apiKey = settings.effectiveApiKey,
                        model = settings.model,
                        preferHandwriting = preferHandwriting,
                    )
                }
            }.getOrElse { error ->
                ScanResult.Error(error.localizedMessage ?: "Couldn't scan that recipe. Please try again.")
            }

            handleScanResult(result, persistedPaths, keepFirstImageOnSuccess = true)
        }
    }

    private suspend fun handleScanResult(
        result: ScanResult,
        persistedPaths: List<String>,
        keepFirstImageOnSuccess: Boolean,
    ) {
        when (result) {
            is ScanResult.Success -> {
                // Delete extra page temp images beyond the recipe cover photo
                val pathsToClean = if (keepFirstImageOnSuccess) persistedPaths.drop(1) else persistedPaths
                pathsToClean.forEach { imageStorage.deleteImageFile(it) }

                // Always save newly scanned single recipes straight to Unorganized (empty category)
                val unorganizedDraft = result.draft.copy(
                    category = "",
                    sourceImagePath = result.draft.sourceImagePath ?: persistedPaths.firstOrNull(),
                )
                val repo = repository
                if (repo != null) {
                    val recipe = unorganizedDraft.toRecipe()
                    val savedId = runCatching { repo.saveRecipe(recipe) }.getOrNull()
                    if (savedId != null && savedId > 0L) {
                        _uiState.update {
                            it.copy(
                                status = ScanUiStatus.SavedSuccess(
                                    recipeId = savedId,
                                    recipeTitle = recipe.title,
                                    previewImagePath = persistedPaths.firstOrNull(),
                                ),
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                status = ScanUiStatus.Error(
                                    message = "Couldn't save recipe to Unorganized. Please try again.",
                                    previewImagePath = null,
                                )
                            )
                        }
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            status = ScanUiStatus.Idle,
                            lastScannedDraft = unorganizedDraft
                        )
                    }
                }
            }

            is ScanResult.MultipleSuccess -> {
                persistedPaths.forEach { imageStorage.deleteImageFile(it) }
                _uiState.update {
                    it.copy(
                        status = ScanUiStatus.Idle,
                        lastScannedBatch = result.batch
                    )
                }
            }

            is ScanResult.NotARecipe -> {
                persistedPaths.forEach { imageStorage.deleteImageFile(it) }
                _uiState.update {
                    it.copy(
                        status = ScanUiStatus.Warning(
                            message = result.reason,
                            previewImagePath = null
                        )
                    )
                }
            }

            is ScanResult.Error -> {
                persistedPaths.forEach { imageStorage.deleteImageFile(it) }
                _uiState.update {
                    it.copy(
                        status = ScanUiStatus.Error(
                            message = result.message,
                            previewImagePath = null
                        )
                    )
                }
            }
        }
    }

    fun completeSavedAnimation() {
        val current = _uiState.value.status as? ScanUiStatus.SavedSuccess
        _uiState.update {
            it.copy(
                status = ScanUiStatus.Idle,
                lastAutoSavedRecipe = current?.let { saved ->
                    AutoSavedRecipeEvent(
                        recipeId = saved.recipeId,
                        title = saved.recipeTitle,
                    )
                } ?: it.lastAutoSavedRecipe,
            )
        }
    }

    fun consumeAutoSavedRecipe() {
        _uiState.update { it.copy(lastAutoSavedRecipe = null) }
    }

    fun retryLastScan() {
        if (lastSourceUris.isEmpty()) return
        scanImageUris(lastSourceUris, preferHandwriting = lastPreferHandwriting)
    }

    fun consumeScannedDraft() {
        _uiState.update { it.copy(lastScannedDraft = null) }
    }

    fun consumeScannedBatch() {
        _uiState.update { it.copy(lastScannedBatch = null) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(status = ScanUiStatus.Idle) }
    }

    companion object {
        fun factory(
            imageStorage: ImageStorage,
            scanner: RecipeScanner,
            apiKeyStore: ApiKeyStore,
            repository: RecipeRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ScanViewModel(imageStorage, scanner, apiKeyStore, repository) as T
            }
        }
    }
}
