package com.recipesnap.app

import android.content.Context
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.RoomRecipeRepository
import com.recipesnap.app.data.gemini.RecipeScanner
import com.recipesnap.app.data.local.ApiKeyStore
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.local.ImageStorage
import com.recipesnap.app.data.local.LegalConsentStore
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.local.RecipeDatabase
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.backup.AutoBackupManager
import com.recipesnap.app.data.scanner.BackgroundScanQueue
import com.recipesnap.app.data.scanner.BatchRecipeImport
import com.recipesnap.app.data.scanner.OnDeviceRecipeScanner
import com.recipesnap.app.data.scanner.ocr.HandwritingPackManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PendingWidgetAction(
    val action: String,
    val nonce: Long = System.nanoTime(),
)

class AppContainer(context: Context) {
    private val database: RecipeDatabase = RecipeDatabase.create(context)
    val imageStorage: ImageStorage = ImageStorage(context)
    val apiKeyStore: ApiKeyStore = ApiKeyStore(context)
    val exploreGroupStore: ExploreGroupStore = ExploreGroupStore(context)
    val measurementPrefs: MeasurementPreferencesStore = MeasurementPreferencesStore(context)
    val legalConsentStore: LegalConsentStore = LegalConsentStore(context)
    val recipeRepository: RecipeRepository = RoomRecipeRepository(
        dao = database.recipeDao(),
        imageStorage = imageStorage,
    )
    val handwritingPackManager: HandwritingPackManager = HandwritingPackManager(context)
    val onDeviceRecipeScanner: OnDeviceRecipeScanner = OnDeviceRecipeScanner(
        context = context,
        handwritingPackManager = handwritingPackManager,
    )
    val recipeScanner: RecipeScanner = onDeviceRecipeScanner
    val backgroundScanQueue: BackgroundScanQueue = BackgroundScanQueue(
        imageStorage = imageStorage,
        scanner = recipeScanner,
        repository = recipeRepository,
        apiKeyStore = apiKeyStore,
        maxConcurrency = BackgroundScanQueue.DEFAULT_MAX_CONCURRENCY,
    )
    val autoBackupManager: AutoBackupManager = AutoBackupManager(
        context = context,
        repository = recipeRepository,
        exploreGroupStore = exploreGroupStore,
    ).apply {
        startObserving()
    }

    private val _pendingDraft = MutableStateFlow<RecipeDraft?>(null)
    val pendingDraft: StateFlow<RecipeDraft?> = _pendingDraft.asStateFlow()

    private val _pendingBatchImport = MutableStateFlow<BatchRecipeImport?>(null)
    val pendingBatchImport: StateFlow<BatchRecipeImport?> = _pendingBatchImport.asStateFlow()

    private val _pendingWidgetAction = MutableStateFlow<PendingWidgetAction?>(null)
    val pendingWidgetAction: StateFlow<PendingWidgetAction?> = _pendingWidgetAction.asStateFlow()

    fun setPendingDraft(draft: RecipeDraft?) {
        _pendingDraft.value = draft
    }

    fun setPendingBatchImport(batch: BatchRecipeImport?) {
        _pendingBatchImport.value = batch
    }

    fun postWidgetAction(action: String) {
        if (action.isNotBlank()) {
            _pendingWidgetAction.value = PendingWidgetAction(action = action)
        }
    }

    fun consumeWidgetAction() {
        _pendingWidgetAction.value = null
    }
}
