package com.recipesnap.app.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.recipesnap.app.data.gemini.RecipeScanner
import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.local.ApiKeyStore
import com.recipesnap.app.data.local.GeminiSettings
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.scanner.CapturedRecipeLine
import com.recipesnap.app.data.scanner.DetectedRecipeBlock
import com.recipesnap.app.data.scanner.LiveRecipeTextClassifier
import com.recipesnap.app.data.scanner.RecipeBlockKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LiveScanPhase {
    WAITING_TO_STEADY,
    SCANNING,
    READY
}

data class LiveScanUiState(
    val phase: LiveScanPhase = LiveScanPhase.WAITING_TO_STEADY,
    val holdProgress: Float = 0f,
    val scanProgress: Float = 0f,
    val capturedLines: List<CapturedRecipeLine> = emptyList(),
    val statusHint: String? = null,
    val isFormatting: Boolean = false,
    val errorMessage: String? = null,
    val hasApiKey: Boolean = false,
    val modelName: String = ApiKeyStore.DEFAULT_MODEL,
    val formattedDraft: RecipeDraft? = null
) {
    val detectedTitle: String?
        get() = capturedLines.firstOrNull { it.kind == RecipeBlockKind.TITLE }?.text

    val hasCapturedContent: Boolean
        get() = capturedLines.isNotEmpty()
}

class LiveScanViewModel(
    private val scanner: RecipeScanner,
    private val settingsFlow: StateFlow<GeminiSettings>
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LiveScanUiState(
            hasApiKey = settingsFlow.value.hasApiKey,
            modelName = settingsFlow.value.model
        )
    )
    val uiState: StateFlow<LiveScanUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsFlow.collect { settings ->
                _uiState.update {
                    it.copy(
                        hasApiKey = settings.hasApiKey,
                        modelName = settings.model
                    )
                }
            }
        }
    }

    fun onFrameRecognized(
        blocks: List<DetectedRecipeBlock>,
        uprightWidth: Int,
        uprightHeight: Int
    ) {
        if (uprightWidth <= 0 || uprightHeight <= 0) return
        _uiState.update { current ->
            if (current.phase != LiveScanPhase.SCANNING || current.isFormatting) {
                current
            } else {
                current.copy(
                    capturedLines = LiveRecipeTextClassifier.mergeContinuousLines(
                        existing = current.capturedLines,
                        frameBlocks = blocks
                    )
                )
            }
        }
    }

    fun updateHoldProgress(progress: Float) {
        _uiState.update { current ->
            if (current.phase != LiveScanPhase.WAITING_TO_STEADY || current.isFormatting) {
                current
            } else {
                val clamped = progress.coerceIn(0f, 1f)
                if (clamped >= 1f) {
                    current.copy(
                        phase = LiveScanPhase.SCANNING,
                        holdProgress = 1f,
                        scanProgress = 0f,
                        statusHint = null
                    )
                } else {
                    current.copy(holdProgress = clamped)
                }
            }
        }
    }

    fun resetSteadyDelay() {
        _uiState.update { current ->
            if (current.phase != LiveScanPhase.WAITING_TO_STEADY) {
                current
            } else if (current.holdProgress != 0f) {
                current.copy(holdProgress = 0f)
            } else {
                current
            }
        }
    }

    fun startScanningNow() {
        _uiState.update { current ->
            if (current.isFormatting || current.phase == LiveScanPhase.SCANNING) {
                current
            } else {
                current.copy(
                    phase = LiveScanPhase.SCANNING,
                    holdProgress = 1f,
                    scanProgress = 0f,
                    statusHint = null,
                    errorMessage = null
                )
            }
        }
    }

    fun updateScanProgress(progress: Float) {
        _uiState.update { current ->
            if (current.phase != LiveScanPhase.SCANNING || current.isFormatting) {
                current
            } else {
                val clamped = progress.coerceIn(0f, 1f)
                if (clamped >= 1f) {
                    if (current.capturedLines.isNotEmpty()) {
                        current.copy(
                            phase = LiveScanPhase.READY,
                            scanProgress = 1f,
                            statusHint = null
                        )
                    } else {
                        current.copy(
                            phase = LiveScanPhase.WAITING_TO_STEADY,
                            holdProgress = 0f,
                            scanProgress = 0f,
                            statusHint = "No recipe text found in box — line up recipe and hold steady"
                        )
                    }
                } else {
                    current.copy(scanProgress = clamped)
                }
            }
        }
    }

    fun scanMore() {
        _uiState.update { current ->
            if (current.isFormatting) {
                current
            } else {
                current.copy(
                    phase = LiveScanPhase.WAITING_TO_STEADY,
                    holdProgress = 0f,
                    scanProgress = 0f,
                    statusHint = "Frame next part of recipe and hold steady",
                    errorMessage = null
                )
            }
        }
    }

    fun rescan() {
        _uiState.update { current ->
            if (current.isFormatting) {
                current
            } else {
                current.copy(
                    phase = LiveScanPhase.WAITING_TO_STEADY,
                    holdProgress = 0f,
                    scanProgress = 0f,
                    capturedLines = emptyList(),
                    statusHint = null,
                    errorMessage = null
                )
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun formatCapturedWithGemini() {
        val current = _uiState.value
        if (current.isFormatting) return
        val settings = settingsFlow.value
        val payloadText = LiveRecipeTextClassifier.buildFormattedScanText(current.capturedLines)
        if (payloadText.isBlank()) {
            _uiState.update {
                it.copy(errorMessage = "Hold steady over a recipe inside the box until scanning finishes.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isFormatting = true, errorMessage = null) }
            when (
                val result = scanner.scanRecipeText(
                    textContent = payloadText,
                    apiKey = settings.effectiveApiKey,
                    model = settings.model
                )
            ) {
                is ScanResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isFormatting = false,
                            formattedDraft = result.draft.copy(category = "")
                        )
                    }
                }

                is ScanResult.MultipleSuccess -> {
                    val combined = result.batch.drafts.reduceOrNull { acc, next ->
                        com.recipesnap.app.data.scanner.MultiRecipeDocumentParser.mergeDrafts(acc, next)
                    }?.copy(category = "")
                    _uiState.update {
                        it.copy(
                            isFormatting = false,
                            formattedDraft = combined,
                            errorMessage = if (combined == null) "Couldn't read a recipe from the scan." else null
                        )
                    }
                }

                is ScanResult.NotARecipe -> {
                    _uiState.update {
                        it.copy(
                            isFormatting = false,
                            errorMessage = result.reason
                        )
                    }
                }

                is ScanResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isFormatting = false,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun consumeFormattedDraft() {
        _uiState.update { it.copy(formattedDraft = null) }
    }

    companion object {
        fun factory(
            scanner: RecipeScanner,
            apiKeyStore: ApiKeyStore
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LiveScanViewModel(scanner, apiKeyStore.settings) as T
            }
        }
    }
}
