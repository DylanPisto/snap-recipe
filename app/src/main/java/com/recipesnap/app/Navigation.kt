package com.recipesnap.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.ui.detail.RecipeDetailScreen
import com.recipesnap.app.ui.feed.RecipeFeedScreen
import com.recipesnap.app.ui.group.GroupRecipesScreen
import com.recipesnap.app.ui.home.HomeScreen
import com.recipesnap.app.ui.home.HomeViewModel
import com.recipesnap.app.ui.legal.LegalConsentScreen
import com.recipesnap.app.ui.qr.QrScanScreen
import com.recipesnap.app.ui.review.BatchImportScreen
import com.recipesnap.app.ui.review.ReviewEditScreen
import com.recipesnap.app.ui.review.ReviewEditViewModel
import com.recipesnap.app.ui.scan.LiveScanScreen
import com.recipesnap.app.ui.scan.LiveScanViewModel
import com.recipesnap.app.ui.scan.RapidScanScreen
import com.recipesnap.app.ui.scan.ScanScreen
import com.recipesnap.app.ui.scan.ScanViewModel
import com.recipesnap.app.ui.settings.SettingsScreen
import com.recipesnap.app.ui.unorganized.UnorganizedScreen

@Composable
fun MainNavigation(container: AppContainer) {
    val safetyState by container.legalConsentStore.state.collectAsStateWithLifecycle()
    if (!safetyState.hasAcceptedCurrentEula) {
        LegalConsentScreen(
            onAccept = container.legalConsentStore::acceptCurrentEula,
        )
        return
    }

    val backStack = rememberNavBackStack(HomeRoute)
    val pendingDraft by container.pendingDraft.collectAsStateWithLifecycle()
    val pendingBatchImport by container.pendingBatchImport.collectAsStateWithLifecycle()
    val pendingWidgetAction by container.pendingWidgetAction.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(pendingWidgetAction) {
        val event = pendingWidgetAction ?: return@LaunchedEffect
        when (event.action) {
            com.recipesnap.app.widget.RecipeScanWidgetProvider.ACTION_QR_SCAN -> {
                container.consumeWidgetAction()
                if (backStack.lastOrNull() != QrScanRoute) {
                    backStack.add(QrScanRoute)
                }
            }
            com.recipesnap.app.widget.RecipeScanWidgetProvider.ACTION_SCAN_PAGE -> {
                container.consumeWidgetAction()
                if (backStack.lastOrNull() != RapidScanRoute) {
                    backStack.add(RapidScanRoute)
                }
            }
            com.recipesnap.app.widget.RecipeScanWidgetProvider.ACTION_PICK_PHOTO -> {
                while (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
            }
        }
    }

    val popBack: () -> Unit = remember(backStack) {
        {
            if (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
        }
    }

    NavDisplay(
        backStack = backStack,
        onBack = popBack,
        transitionSpec = {
            (slideInHorizontally(
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                initialOffsetX = { fullWidth -> (fullWidth * 0.22f).toInt() },
            ) + fadeIn(tween(180, easing = FastOutSlowInEasing))) togetherWith
                (slideOutHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    targetOffsetX = { fullWidth -> -(fullWidth * 0.08f).toInt() },
                ) + fadeOut(tween(160, easing = FastOutSlowInEasing)))
        },
        popTransitionSpec = {
            (slideInHorizontally(
                animationSpec = tween(190, easing = FastOutSlowInEasing),
                initialOffsetX = { fullWidth -> -(fullWidth * 0.12f).toInt() },
            ) + fadeIn(tween(160, easing = FastOutSlowInEasing))) togetherWith
                (slideOutHorizontally(
                    animationSpec = tween(190, easing = FastOutSlowInEasing),
                    targetOffsetX = { fullWidth -> (fullWidth * 0.28f).toInt() },
                ) + fadeOut(tween(150, easing = FastOutSlowInEasing)))
        },
        predictivePopTransitionSpec = { swipeEdge ->
            val direction = if (swipeEdge == 1) -1 else 1
            (slideInHorizontally(
                animationSpec = tween(200, easing = FastOutSlowInEasing),
                initialOffsetX = { fullWidth -> -direction * (fullWidth * 0.14f).toInt() },
            ) + fadeIn(tween(160))) togetherWith
                (slideOutHorizontally(
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    targetOffsetX = { fullWidth -> (fullWidth * 0.35f).toInt() * direction },
                ) + fadeOut(tween(160)))
        },
        entryProvider = entryProvider {
            entry<HomeRoute> {
                val homeViewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.factory(
                        repository = container.recipeRepository,
                        apiKeyStore = container.apiKeyStore,
                        exploreGroupStore = container.exploreGroupStore,
                    ),
                )
                val homeScanViewModel: ScanViewModel = viewModel(
                    factory = ScanViewModel.factory(
                        imageStorage = container.imageStorage,
                        scanner = container.recipeScanner,
                        apiKeyStore = container.apiKeyStore,
                        repository = container.recipeRepository,
                    ),
                )
                HomeScreen(
                    viewModel = homeViewModel,
                    scanViewModel = homeScanViewModel,
                    backgroundScanQueue = container.backgroundScanQueue,
                    autoBackupManager = container.autoBackupManager,
                    legalConsentStore = container.legalConsentStore,
                    onDeviceScanner = container.onDeviceRecipeScanner,
                    measurementPrefs = container.measurementPrefs,
                    exploreGroupStore = container.exploreGroupStore,
                    repository = container.recipeRepository,
                    pendingWidgetAction = pendingWidgetAction,
                    onConsumeWidgetAction = container::consumeWidgetAction,
                    onAddManualClick = {
                        container.setPendingDraft(RecipeDraft())
                        backStack.add(ReviewEditRoute)
                    },
                    onRapidScanClick = {
                        backStack.add(RapidScanRoute)
                    },
                    onCameraClick = {
                        backStack.add(RapidScanRoute)
                    },
                    onRecipeScanned = { draft ->
                        container.setPendingDraft(draft)
                        backStack.add(ReviewEditRoute)
                    },
                    onBatchRecipesScanned = { batch ->
                        container.setPendingBatchImport(batch)
                        backStack.add(BatchImportRoute)
                    },
                    onOpenRecipeDetail = { recipeId ->
                        backStack.add(RecipeDetailRoute(recipeId))
                    },
                    onOpenGroupFeed = { groupName ->
                        backStack.add(GroupRecipesRoute(groupName = groupName))
                    },
                    onOpenSearchGroupFeed = { groupName ->
                        backStack.add(
                            RecipeFeedRoute(
                                title = groupName,
                                category = groupName,
                            ),
                        )
                    },
                    onOpenSearchFeed = { query ->
                        backStack.add(
                            RecipeFeedRoute(
                                title = "\"$query\"",
                                searchQuery = query,
                            ),
                        )
                    },
                    onOpenFavoritesFeed = {
                        backStack.add(
                            GroupRecipesRoute(
                                groupName = RecipeFilter.FAVORITES_LABEL,
                                favoritesOnly = true,
                            ),
                        )
                    },
                    onOpenUnorganized = {
                        backStack.add(
                            RecipeFeedRoute(
                                title = RecipeFilter.UNORGANIZED_LABEL,
                                category = RecipeFilter.UNORGANIZED_LABEL,
                            ),
                        )
                    },
                    onOpenQrScanner = {
                        backStack.add(QrScanRoute)
                    },
                )
            }

            entry<GroupRecipesRoute> { route ->
                GroupRecipesScreen(
                    groupName = route.groupName,
                    favoritesOnly = route.favoritesOnly,
                    repository = container.recipeRepository,
                    measurementPrefs = container.measurementPrefs,
                    onBack = popBack,
                    onOpenRecipeDetail = { recipeId ->
                        backStack.add(RecipeDetailRoute(recipeId))
                    },
                    onScanClick = {
                        backStack.add(RapidScanRoute)
                    },
                )
            }

            entry<UnorganizedRoute> {
                UnorganizedScreen(
                    repository = container.recipeRepository,
                    exploreGroupStore = container.exploreGroupStore,
                    backgroundScanQueue = container.backgroundScanQueue,
                    onBack = popBack,
                    onOpenRecipeDetail = { id ->
                        backStack.add(RecipeDetailRoute(id))
                    },
                    onOpenUnorganizedFeed = {
                        backStack.add(
                            RecipeFeedRoute(
                                title = RecipeFilter.UNORGANIZED_LABEL,
                                category = RecipeFilter.UNORGANIZED_LABEL,
                            ),
                        )
                    },
                )
            }

            entry<QrScanRoute> {
                QrScanScreen(
                    repository = container.recipeRepository,
                    exploreGroupStore = container.exploreGroupStore,
                    onBack = popBack,
                )
            }

            entry<RecipeFeedRoute> { route ->
                RecipeFeedScreen(
                    feedTitle = route.title,
                    category = route.category,
                    searchQuery = route.searchQuery,
                    favoritesOnly = route.favoritesOnly,
                    initialRecipeId = route.initialRecipeId,
                    sortAlphabetically = route.sortAlphabetically,
                    repository = container.recipeRepository,
                    exploreGroupStore = container.exploreGroupStore,
                    measurementPrefs = container.measurementPrefs,
                    backgroundScanQueue = container.backgroundScanQueue,
                    onBack = popBack,
                    onOpenRecipeDetail = { id ->
                        backStack.add(RecipeDetailRoute(id))
                    },
                    onEditRecipe = { recipe ->
                        container.setPendingDraft(RecipeDraft.fromRecipe(recipe))
                        backStack.add(ReviewEditRoute)
                    },
                    onScanClick = {
                        backStack.add(RapidScanRoute)
                    },
                )
            }

            entry<RapidScanRoute> {
                RapidScanScreen(
                    backgroundScanQueue = container.backgroundScanQueue,
                    handwritingPackInstalled = container.handwritingPackManager.isInstalled(),
                    onBack = popBack,
                    onOpenUnorganized = {
                        popBack()
                        backStack.add(
                            RecipeFeedRoute(
                                title = RecipeFilter.UNORGANIZED_LABEL,
                                category = RecipeFilter.UNORGANIZED_LABEL,
                            ),
                        )
                    },
                )
            }

            entry<LiveScanRoute> {
                val liveScanViewModel: LiveScanViewModel = viewModel(
                    factory = LiveScanViewModel.factory(
                        scanner = container.recipeScanner,
                        apiKeyStore = container.apiKeyStore,
                    ),
                )
                LiveScanScreen(
                    viewModel = liveScanViewModel,
                    onBack = popBack,
                    onOpenPhotoUpload = {
                        popBack()
                        backStack.add(ScanRoute(ScanAction.PICK_PHOTO))
                    },
                    onOpenSettings = {
                        backStack.add(SettingsRoute)
                    },
                    onRecipeFormatted = { draft ->
                        container.setPendingDraft(draft)
                        popBack()
                        backStack.add(ReviewEditRoute)
                    },
                )
            }

            entry<ScanRoute> { route ->
                val scanViewModel: ScanViewModel = viewModel(
                    factory = ScanViewModel.factory(
                        imageStorage = container.imageStorage,
                        scanner = container.recipeScanner,
                        apiKeyStore = container.apiKeyStore,
                        repository = container.recipeRepository,
                    ),
                )
                ScanScreen(
                    viewModel = scanViewModel,
                    onDeviceScanner = container.onDeviceRecipeScanner,
                    initialAction = route.initialAction,
                    onBack = popBack,
                    onOpenSettings = {
                        backStack.add(SettingsRoute)
                    },
                    onRecipeScanned = { draft ->
                        container.setPendingDraft(draft)
                        popBack()
                        backStack.add(ReviewEditRoute)
                    },
                    onRecipeAutoSaved = { _ ->
                        popBack()
                    },
                    onBatchRecipesScanned = { batch ->
                        container.setPendingBatchImport(batch)
                        popBack()
                        backStack.add(BatchImportRoute)
                    },
                )
            }

            entry<ReviewEditRoute> {
                val initialDraft = pendingDraft ?: RecipeDraft()
                val reviewKey = "review_${initialDraft.editingRecipeId ?: "new"}_" +
                    "${initialDraft.sourceImagePath ?: "manual"}_${initialDraft.title.hashCode()}"
                val reviewViewModel: ReviewEditViewModel = viewModel(
                    key = reviewKey,
                    factory = ReviewEditViewModel.factory(
                        initialDraft = initialDraft,
                        repository = container.recipeRepository,
                    ),
                )
                ReviewEditScreen(
                    viewModel = reviewViewModel,
                    onBack = {
                        if (initialDraft.editingRecipeId == null && initialDraft.sourceImagePath != null) {
                            container.imageStorage.deleteImageFile(initialDraft.sourceImagePath)
                        }
                        container.setPendingDraft(null)
                        popBack()
                    },
                    onSaved = { savedId ->
                        container.setPendingDraft(null)
                        popBack()
                        if (backStack.lastOrNull() != RecipeDetailRoute(savedId)) {
                            backStack.add(RecipeDetailRoute(savedId))
                        }
                    },
                )
            }

            entry<BatchImportRoute> {
                val batch = pendingBatchImport
                if (batch != null) {
                    BatchImportScreen(
                        batch = batch,
                        repository = container.recipeRepository,
                        exploreGroupStore = container.exploreGroupStore,
                        onBack = {
                            container.setPendingBatchImport(null)
                            popBack()
                        },
                        onImported = {
                            container.setPendingBatchImport(null)
                            popBack()
                        },
                    )
                }
            }

            entry<RecipeDetailRoute> { route ->
                RecipeDetailScreen(
                    recipeId = route.recipeId,
                    repository = container.recipeRepository,
                    exploreGroupStore = container.exploreGroupStore,
                    measurementPrefs = container.measurementPrefs,
                    onBack = popBack,
                    onEdit = { recipe ->
                        container.setPendingDraft(RecipeDraft.fromRecipe(recipe))
                        backStack.add(ReviewEditRoute)
                    },
                )
            }

            entry<SettingsRoute> {
                val settingsScanViewModel: ScanViewModel = viewModel(
                    factory = ScanViewModel.factory(
                        imageStorage = container.imageStorage,
                        scanner = container.recipeScanner,
                        apiKeyStore = container.apiKeyStore,
                        repository = container.recipeRepository,
                    ),
                )
                val settingsScanState by settingsScanViewModel.uiState.collectAsStateWithLifecycle()
                androidx.compose.runtime.LaunchedEffect(settingsScanState.lastScannedBatch) {
                    val batch = settingsScanState.lastScannedBatch
                    if (batch != null) {
                        settingsScanViewModel.consumeScannedBatch()
                        container.setPendingBatchImport(batch)
                        backStack.add(BatchImportRoute)
                    }
                }
                androidx.compose.runtime.LaunchedEffect(settingsScanState.status) {
                    if (settingsScanState.status is com.recipesnap.app.ui.scan.ScanUiStatus.SavedSuccess) {
                        settingsScanViewModel.completeSavedAnimation()
                    }
                }
                SettingsScreen(
                    onDeviceScanner = container.onDeviceRecipeScanner,
                    measurementPrefs = container.measurementPrefs,
                    exploreGroupStore = container.exploreGroupStore,
                    repository = container.recipeRepository,
                    autoBackupManager = container.autoBackupManager,
                    legalConsentStore = container.legalConsentStore,
                    onOpenQrScanner = {
                        backStack.add(QrScanRoute)
                    },
                    onImportDocUri = { uri ->
                        settingsScanViewModel.scanUri(uri, "Online download")
                    },
                    onBack = popBack,
                )
            }
        },
    )
}
