package com.recipesnap.app.ui.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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

    data class Warning(
        val message: String,
        val previewImagePath: String?
    ) : ScanUiStatus

    data class Error(
        val message: String,
        val previewImagePath: String?
    ) : ScanUiStatus
}

data class ScanUiState(
    val status: ScanUiStatus = ScanUiStatus.Idle,
    val hasApiKey: Boolean = false,
    val modelName: String = ApiKeyStore.DEFAULT_MODEL,
    val lastScannedDraft: RecipeDraft? = null,
    val lastScannedBatch: BatchRecipeImport? = null
)

class ScanViewModel(
    private val imageStorage: ImageStorage,
    private val scanner: RecipeScanner,
    private val apiKeyStore: ApiKeyStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ScanUiState(
            hasApiKey = apiKeyStore.settings.value.hasApiKey,
            modelName = apiKeyStore.settings.value.model
        )
    )
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    private var lastSourceUri: Uri? = null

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

    fun createTempCameraUri(): Uri = imageStorage.createTempCameraCaptureUri()

    fun scanUri(uri: Uri, initialSourceLabel: String? = null) {
        lastSourceUri = uri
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
                is PreparedScanMedia.Image -> "recipe photo"
                is PreparedScanMedia.Document -> prepared.displayName
                is PreparedScanMedia.PlainText -> prepared.displayName
            }

            _uiState.update {
                it.copy(status = ScanUiStatus.Scanning(previewImagePath = persistedImagePath, sourceLabel = label))
            }

            val result = when (prepared) {
                is PreparedScanMedia.Image -> scanner.scanRecipeImage(
                    base64Image = prepared.base64Jpeg,
                    mimeType = prepared.mimeType,
                    apiKey = settings.effectiveApiKey,
                    model = settings.model,
                    sourceImagePath = prepared.persistedFilePath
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

            when (result) {
                is ScanResult.Success -> {
                    _uiState.update {
                        it.copy(
                            status = ScanUiStatus.Idle,
                            lastScannedDraft = result.draft
                        )
                    }
                }

                is ScanResult.MultipleSuccess -> {
                    imageStorage.deleteImageFile(persistedImagePath)
                    _uiState.update {
                        it.copy(
                            status = ScanUiStatus.Idle,
                            lastScannedBatch = result.batch
                        )
                    }
                }

                is ScanResult.NotARecipe -> {
                    imageStorage.deleteImageFile(persistedImagePath)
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
                    imageStorage.deleteImageFile(persistedImagePath)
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
    }

    fun retryLastScan() {
        val uri = lastSourceUri ?: return
        scanUri(uri)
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
            apiKeyStore: ApiKeyStore
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ScanViewModel(imageStorage, scanner, apiKeyStore) as T
            }
        }
    }
}
