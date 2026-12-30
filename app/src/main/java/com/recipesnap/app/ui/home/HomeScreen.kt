package com.recipesnap.app.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwipeVertical
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.BoxSize
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.local.LegalConsentStore
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.model.RecipeGroup
import com.recipesnap.app.data.backup.AutoBackupManager
import com.recipesnap.app.data.scanner.BackgroundScanQueue
import com.recipesnap.app.data.scanner.BackgroundScanQueueState
import com.recipesnap.app.data.scanner.BatchRecipeImport
import com.recipesnap.app.data.scanner.OnDeviceRecipeScanner
import com.recipesnap.app.ui.components.flowingPastelBrushForGrid
import com.recipesnap.app.ui.components.flowingQuickPillBrush
import com.recipesnap.app.ui.scan.ScanAnimationOverlay
import com.recipesnap.app.ui.scan.ScanUiStatus
import com.recipesnap.app.ui.scan.ScanViewModel
import com.recipesnap.app.ui.settings.SettingsContent
import kotlinx.coroutines.launch

private val IMPORT_FILE_MIME_TYPES = arrayOf(
    "application/vnd.google-apps.document",
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "text/plain",
    "text/markdown",
    "image/*",
)

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    scanViewModel: ScanViewModel,
    backgroundScanQueue: BackgroundScanQueue,
    autoBackupManager: AutoBackupManager? = null,
    legalConsentStore: LegalConsentStore? = null,
    onDeviceScanner: OnDeviceRecipeScanner,
    measurementPrefs: MeasurementPreferencesStore,
    exploreGroupStore: ExploreGroupStore,
    repository: RecipeRepository,
    pendingWidgetAction: com.recipesnap.app.PendingWidgetAction? = null,
    onConsumeWidgetAction: () -> Unit = {},
    onAddManualClick: () -> Unit,
    onRapidScanClick: () -> Unit,
    onCameraClick: () -> Unit,
    onRecipeScanned: (RecipeDraft) -> Unit,
    onBatchRecipesScanned: (BatchRecipeImport) -> Unit = {},
    onOpenRecipeDetail: (Long) -> Unit = {},
    onOpenGroupFeed: (String) -> Unit,
    onOpenSearchGroupFeed: (String) -> Unit,
    onOpenSearchFeed: (String) -> Unit,
    onOpenFavoritesFeed: () -> Unit,
    onOpenUnorganized: () -> Unit,
    onOpenQrScanner: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scanUiState by scanViewModel.uiState.collectAsStateWithLifecycle()
    val backgroundScanState by backgroundScanQueue.state.collectAsStateWithLifecycle()
    val boxSize by measurementPrefs.boxSize.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.LIBRARY) }
    var isAddMenuOpen by rememberSaveable { mutableStateOf(false) }
    var showAddGroupDialog by rememberSaveable { mutableStateOf(false) }
    var newGroupName by rememberSaveable { mutableStateOf("") }
    var isDraggingGroup by remember { mutableStateOf(false) }
    var pendingDeleteGroup by remember { mutableStateOf<RecipeGroup?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris ->
        if (uris.isNotEmpty()) {
            backgroundScanQueue.enqueueImageUris(uris)
            scope.launch {
                val label = if (uris.size == 1) "photo" else "${uris.size} photos"
                val result = snackbarHostState.showSnackbar(
                    message = "Scanning $label in background → Unorganized",
                    actionLabel = "View",
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    onOpenUnorganized()
                }
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scanViewModel.scanUri(uri)
        }
    }

    LaunchedEffect(pendingWidgetAction) {
        val event = pendingWidgetAction ?: return@LaunchedEffect
        when (event.action) {
            com.recipesnap.app.widget.RecipeScanWidgetProvider.ACTION_SCAN_PAGE -> {
                onConsumeWidgetAction()
                isAddMenuOpen = false
                selectedTab = HomeTab.LIBRARY
                onRapidScanClick()
            }
            com.recipesnap.app.widget.RecipeScanWidgetProvider.ACTION_PICK_PHOTO -> {
                onConsumeWidgetAction()
                isAddMenuOpen = false
                selectedTab = HomeTab.LIBRARY
                pickPhotoLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            }
        }
    }

    LaunchedEffect(scanUiState.lastScannedDraft) {
        val draft = scanUiState.lastScannedDraft
        if (draft != null) {
            scanViewModel.consumeScannedDraft()
            onRecipeScanned(draft)
        }
    }

    LaunchedEffect(scanUiState.lastAutoSavedRecipe) {
        val saved = scanUiState.lastAutoSavedRecipe
        if (saved != null) {
            scanViewModel.consumeAutoSavedRecipe()
            val result = snackbarHostState.showSnackbar(
                message = "Saved \"${saved.title}\" to Unorganized",
                actionLabel = "View",
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onOpenRecipeDetail(saved.recipeId)
            }
        }
    }

    LaunchedEffect(scanUiState.lastScannedBatch) {
        val batch = scanUiState.lastScannedBatch
        if (batch != null) {
            scanViewModel.consumeScannedBatch()
            onBatchRecipesScanned(batch)
        }
    }

    LaunchedEffect(scanUiState.status) {
        when (val status = scanUiState.status) {
            is ScanUiStatus.Warning -> {
                scanViewModel.clearMessage()
                snackbarHostState.showSnackbar(status.message)
            }
            is ScanUiStatus.Error -> {
                scanViewModel.clearMessage()
                snackbarHostState.showSnackbar(status.message)
            }
            else -> Unit
        }
    }

    if (showAddGroupDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddGroupDialog = false
                newGroupName = ""
            },
            title = { Text("New Recipe Group") },
            text = {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Group name") },
                    placeholder = { Text("e.g. Pastry, Sauces, Bread") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = newGroupName.trim()
                        if (clean.isNotEmpty()) {
                            viewModel.addExploreGroup(clean)
                        }
                        newGroupName = ""
                        showAddGroupDialog = false
                    },
                    enabled = newGroupName.trim().isNotEmpty(),
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        newGroupName = ""
                        showAddGroupDialog = false
                    },
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    pendingDeleteGroup?.let { groupToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteGroup = null },
            title = { Text("Delete \"${groupToDelete.name}\"?") },
            text = {
                val message = if (groupToDelete.count > 0) {
                    val countLabel = if (groupToDelete.count == 1) {
                        "1 recipe"
                    } else {
                        "${groupToDelete.count} recipes"
                    }
                    val pronoun = if (groupToDelete.count == 1) "it" else "them"
                    "This group has $countLabel. Deleting it will move $pronoun into Unorganised."
                } else {
                    "Remove \"${groupToDelete.name}\" from The Library?"
                }
                Text(message)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteGroup = null
                        viewModel.deleteExploreGroup(groupToDelete.name)
                        scope.launch {
                            val snackbarText = if (groupToDelete.count > 0) {
                                "Deleted \"${groupToDelete.name}\" — recipes moved to Unorganised"
                            } else {
                                "Deleted \"${groupToDelete.name}\""
                            }
                            snackbarHostState.showSnackbar(snackbarText)
                        }
                    },
                ) {
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteGroup = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFFFCF4F2),
                        Color(0xFFFAF5EC),
                        Color(0xFFF3F6F2),
                    ),
                ),
            ),
    ) {
        Scaffold(
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Snap recipe",
                        color = Color(0xFF261D1A),
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 92.dp),
                )
            },
            containerColor = Color.Transparent,
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (selectedTab) {
                    HomeTab.LIBRARY -> ExploreTabContent(
                        uiState = uiState,
                        backgroundScanState = backgroundScanState,
                        boxSize = boxSize,
                        onOpenGroupFeed = onOpenGroupFeed,
                        onOpenFavoritesFeed = onOpenFavoritesFeed,
                        onOpenUnorganized = onOpenUnorganized,
                        onMoveGroup = viewModel::moveExploreGroup,
                        onAddGroupClick = { showAddGroupDialog = true },
                        onDraggingGroupChange = { isDraggingGroup = it },
                        onRequestDeleteGroup = { pendingDeleteGroup = it },
                    )
                    HomeTab.SEARCH -> SearchTabContent(
                        uiState = uiState,
                        onSearchQueryChange = viewModel::onSearchQueryChange,
                        onOpenSearchFeed = onOpenSearchFeed,
                        onOpenGroupFeed = onOpenSearchGroupFeed,
                    )
                    HomeTab.SETTINGS -> SettingsContent(
                        onDeviceScanner = onDeviceScanner,
                        measurementPrefs = measurementPrefs,
                        exploreGroupStore = exploreGroupStore,
                        repository = repository,
                        autoBackupManager = autoBackupManager,
                        legalConsentStore = legalConsentStore,
                        onOpenQrScanner = onOpenQrScanner,
                        onImportDocUri = { uri ->
                            scanViewModel.scanUri(uri, "Cookbook doc")
                        },
                        snackbarHostState = snackbarHostState,
                        modifier = Modifier.fillMaxSize(),
                        bottomSpacing = 120.dp,
                        paintBackground = false,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = isAddMenuOpen,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { isAddMenuOpen = false },
                    ),
            )
        }

        AnimatedVisibility(
            visible = !isDraggingGroup,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            FloatingBubbleBottomDock(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    isAddMenuOpen = false
                    selectedTab = tab
                },
                addMenuOpen = isAddMenuOpen,
                onToggleAddMenu = { isAddMenuOpen = !isAddMenuOpen },
                onManualAdd = {
                    isAddMenuOpen = false
                    onAddManualClick()
                },
                onScanPage = {
                    isAddMenuOpen = false
                    onRapidScanClick()
                },
                onUploadPhoto = {
                    isAddMenuOpen = false
                    pickPhotoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onImportFile = {
                    isAddMenuOpen = false
                    openDocumentLauncher.launch(IMPORT_FILE_MIME_TYPES)
                },
            )
        }

        var lastOverlayState by remember { mutableStateOf<ScanUiStatus?>(null) }
        val currentOverlayState = when (val s = scanUiState.status) {
            is ScanUiStatus.Scanning, is ScanUiStatus.SavedSuccess -> s
            else -> null
        }
        if (currentOverlayState != null) {
            lastOverlayState = currentOverlayState
        }

        AnimatedVisibility(
            visible = currentOverlayState != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(260)),
        ) {
            val overlay = currentOverlayState ?: lastOverlayState
            if (overlay != null) {
                val isSuccess = overlay is ScanUiStatus.SavedSuccess
                val previewPath = when (overlay) {
                    is ScanUiStatus.Scanning -> overlay.previewImagePath
                    is ScanUiStatus.SavedSuccess -> overlay.previewImagePath
                    else -> null
                }
                val title = when (overlay) {
                    is ScanUiStatus.SavedSuccess -> "Saved to Unorganized"
                    is ScanUiStatus.Scanning -> "Scanning ${overlay.sourceLabel ?: "recipe"}..."
                    else -> ""
                }
                val subtitle = when (overlay) {
                    is ScanUiStatus.SavedSuccess -> overlay.recipeTitle
                    is ScanUiStatus.Scanning -> "Reading ingredients & method offline"
                    else -> ""
                }
                ScanAnimationOverlay(
                    isSuccess = isSuccess,
                    previewImagePath = previewPath,
                    titleText = title,
                    subtitleText = subtitle,
                    onSuccessAnimationComplete = scanViewModel::completeSavedAnimation,
                )
            }
        }
    }
}

@Composable
private fun ExploreTabContent(
    uiState: HomeUiState,
    backgroundScanState: BackgroundScanQueueState,
    boxSize: BoxSize,
    onOpenGroupFeed: (String) -> Unit,
    onOpenFavoritesFeed: () -> Unit,
    onOpenUnorganized: () -> Unit,
    onMoveGroup: (String, String) -> Unit,
    onAddGroupClick: () -> Unit,
    onDraggingGroupChange: (Boolean) -> Unit,
    onRequestDeleteGroup: (RecipeGroup) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var draggedGroupName by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var isHoveringDelete by remember { mutableStateOf(false) }
    var deleteZoneBounds by remember { mutableStateOf<Rect?>(null) }
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }

    val latestOnMoveGroup by rememberUpdatedState(onMoveGroup)
    val latestOnRequestDeleteGroup by rememberUpdatedState(onRequestDeleteGroup)
    val latestGroups by rememberUpdatedState(uiState.groups)

    LaunchedEffect(draggedGroupName) {
        onDraggingGroupChange(draggedGroupName != null)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.isLoading) {
            return
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(boxSize.libraryColumns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 116.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            userScrollEnabled = draggedGroupName == null,
        ) {
            item(
                key = "__quick_access__",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val favoritesBrush = remember { flowingQuickPillBrush(true) }
                    ExploreQuickPill(
                        label = RecipeFilter.FAVORITES_LABEL,
                        count = uiState.favoriteCount,
                        icon = Icons.Filled.Favorite,
                        iconTint = Color(0xFFD94356),
                        backgroundBrush = favoritesBrush,
                        onClick = onOpenFavoritesFeed,
                        modifier = Modifier.weight(1f),
                    )
                    val unorganizedBrush = remember { flowingQuickPillBrush(false) }
                    ExploreQuickPill(
                        label = RecipeFilter.UNORGANIZED_LABEL,
                        count = uiState.unorganizedCount,
                        icon = Icons.Outlined.BookmarkBorder,
                        iconTint = Color(0xFF5D4B43),
                        backgroundBrush = unorganizedBrush,
                        backgroundScanState = backgroundScanState,
                        onClick = onOpenUnorganized,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Recipe Groups",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (uiState.groups.isNotEmpty()) {
                            "Tap to open • Hold & drag to move or delete"
                        } else {
                            "Tap + below to add a new group."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            itemsIndexed(
                items = uiState.groups,
                key = { _, group -> group.name },
            ) { index, group ->
                val isDragging = draggedGroupName == group.name
                val isCardHoveringDelete = isDragging && isHoveringDelete
                val scale by animateFloatAsState(
                    targetValue = when {
                        isCardHoveringDelete -> 0.86f
                        isDragging -> 1.06f
                        else -> 1f
                    },
                    label = "groupHoverScale",
                )

                Box(
                    modifier = Modifier
                        .animateItem()
                        .zIndex(if (isDragging) 10f else 0f)
                        .onGloballyPositioned { coords ->
                            itemBounds[group.name] = coords.boundsInRoot()
                        }
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = dragOffset.x
                                translationY = dragOffset.y
                            }
                            scaleX = scale
                            scaleY = scale
                            alpha = if (isCardHoveringDelete) 0.85f else 1f
                        }
                        .pointerInput(group.name) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draggedGroupName = group.name
                                    dragOffset = Offset.Zero
                                    isHoveringDelete = false
                                },
                                onDragEnd = {
                                    val shouldDelete = isHoveringDelete
                                    val target = latestGroups.firstOrNull {
                                        it.name.equals(group.name, ignoreCase = true)
                                    }
                                    draggedGroupName = null
                                    dragOffset = Offset.Zero
                                    isHoveringDelete = false
                                    if (shouldDelete && target != null) {
                                        latestOnRequestDeleteGroup(target)
                                    }
                                },
                                onDragCancel = {
                                    draggedGroupName = null
                                    dragOffset = Offset.Zero
                                    isHoveringDelete = false
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffset += dragAmount
                                    val currentRect = itemBounds[group.name] ?: return@detectDragGesturesAfterLongPress
                                    val hoveredCenter = currentRect.center + dragOffset
                                    val dz = deleteZoneBounds
                                    val overDelete = dz != null && Rect(
                                        left = dz.left - 36f,
                                        top = dz.top - 52f,
                                        right = dz.right + 36f,
                                        bottom = dz.bottom + 52f,
                                    ).contains(hoveredCenter)

                                    if (overDelete != isHoveringDelete) {
                                        isHoveringDelete = overDelete
                                        if (overDelete) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    }

                                    if (!overDelete) {
                                        val targetEntry = itemBounds.entries.firstOrNull { (name, rect) ->
                                            name != group.name && rect.contains(hoveredCenter)
                                        }
                                        if (targetEntry != null) {
                                            val targetRect = targetEntry.value
                                            latestOnMoveGroup(group.name, targetEntry.key)
                                            dragOffset += currentRect.topLeft - targetRect.topLeft
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    RecipeGroupCard(
                        group = group,
                        gridIndex = index,
                        boxSize = boxSize,
                        isDragging = isDragging,
                        isHoveringDelete = isCardHoveringDelete,
                        onClick = {
                            if (draggedGroupName == null) {
                                onOpenGroupFeed(group.name)
                            }
                        },
                    )
                }
            }

            item(
                key = "__add_group__",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                AddGroupTile(onClick = onAddGroupClick)
            }
        }

        AnimatedVisibility(
            visible = draggedGroupName != null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
                .zIndex(20f),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            val zoneScale by animateFloatAsState(
                targetValue = if (isHoveringDelete) 1.08f else 1f,
                label = "deleteZoneScale",
            )
            val zoneContainerColor by animateColorAsState(
                targetValue = if (isHoveringDelete) Color(0xFFD9383A) else Color(0xFFFFF4F4),
                label = "deleteZoneColor",
            )
            val zoneContentColor by animateColorAsState(
                targetValue = if (isHoveringDelete) Color.White else Color(0xFFB3261E),
                label = "deleteZoneContentColor",
            )

            Surface(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        deleteZoneBounds = coords.boundsInRoot()
                    }
                    .graphicsLayer {
                        scaleX = zoneScale
                        scaleY = zoneScale
                    },
                shape = RoundedCornerShape(28.dp),
                color = zoneContainerColor,
                shadowElevation = if (isHoveringDelete) 16.dp else 8.dp,
                border = BorderStroke(
                    width = if (isHoveringDelete) 2.dp else 1.5.dp,
                    color = if (isHoveringDelete) Color(0xFFFFB4AB) else Color(0xFFE5A4A0),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete group",
                        tint = zoneContentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = if (isHoveringDelete) "Release to delete" else "Drag here to delete",
                        color = zoneContentColor,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddGroupTile(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(50.dp),
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.78f),
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.92f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Add group",
                    tint = Color(0xFF261D1A),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchTabContent(
    uiState: HomeUiState,
    onSearchQueryChange: (String) -> Unit,
    onOpenSearchFeed: (String) -> Unit,
    onOpenGroupFeed: (String) -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val submitSearch = remember(uiState, keyboardController, onOpenSearchFeed) {
        {
            val query = uiState.searchQuery.trim()
            if (query.isNotEmpty()) {
                keyboardController?.hide()
                onOpenSearchFeed(query)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            placeholder = { Text("Search word or ingredient (e.g. rhubarb)") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                )
            },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
        )

        if (uiState.searchQuery.trim().isNotEmpty()) {
            SearchLaunchCard(
                query = uiState.searchQuery.trim(),
                matchCount = uiState.searchMatchCount,
                onLaunchFeed = submitSearch,
            )
        }

        if (uiState.totalRecipeCount == 0) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "No recipes saved yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Use the + button at the bottom to scan a recipe with your camera, upload from docs, or enter one manually.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            if (uiState.suggestedIngredients.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Quick Ingredient Search",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        uiState.suggestedIngredients.forEach { term ->
                            AssistChip(
                                onClick = {
                                    onSearchQueryChange(term)
                                    onOpenSearchFeed(term)
                                },
                                label = { Text(term) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            if (uiState.groups.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Browse by Group",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        uiState.groups.forEach { group ->
                            AssistChip(
                                onClick = { onOpenGroupFeed(group.name) },
                                label = { Text("${group.name} (${group.count})") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.SwipeVertical,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(116.dp))
    }
}

@Composable
private fun FloatingBubbleBottomDock(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    addMenuOpen: Boolean,
    onToggleAddMenu: () -> Unit,
    onManualAdd: () -> Unit,
    onScanPage: () -> Unit,
    onUploadPhoto: () -> Unit,
    onImportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val plusRotation by animateFloatAsState(
        targetValue = if (addMenuOpen) 45f else 0f,
        label = "plusRotation",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedVisibility(
            visible = addMenuOpen,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 336.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                tonalElevation = 4.dp,
                shadowElevation = 10.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AddOptionTile(
                        icon = Icons.Outlined.DocumentScanner,
                        label = "Scan",
                        emphasized = true,
                        onClick = onScanPage,
                        modifier = Modifier.weight(1f),
                    )
                    AddOptionTile(
                        icon = Icons.Outlined.PhotoLibrary,
                        label = "Photo",
                        onClick = onUploadPhoto,
                        modifier = Modifier.weight(1f),
                    )
                    AddOptionTile(
                        icon = Icons.Outlined.UploadFile,
                        label = "Import",
                        onClick = onImportFile,
                        modifier = Modifier.weight(1f),
                    )
                    AddOptionTile(
                        icon = Icons.Outlined.Edit,
                        label = "Write",
                        onClick = onManualAdd,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(34.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 6.dp,
                shadowElevation = 12.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeTab.entries.forEach { tab ->
                        FloatingBubbleTabItem(
                            tab = tab,
                            selected = selectedTab == tab,
                            onClick = { onSelectTab(tab) },
                        )
                    }
                }
            }

            FloatingActionButton(
                onClick = onToggleAddMenu,
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 8.dp,
                    pressedElevation = 12.dp,
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = if (addMenuOpen) "Close add menu" else "Add recipe",
                    modifier = Modifier
                        .size(26.dp)
                        .rotate(plusRotation),
                )
            }
        }
    }
}

@Composable
private fun FloatingBubbleTabItem(
    tab: HomeTab,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        label = "tabContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "tabContentColor",
    )

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(28.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
            contentDescription = tab.label,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
        AnimatedVisibility(visible = selected) {
            Text(
                text = tab.label,
                color = contentColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AddOptionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val badgeBg = if (emphasized) {
        MaterialTheme.colorScheme.primary
    } else {
        Color(0xFFF3ECE7)
    }
    val iconTint = if (emphasized) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        Color(0xFF4A3D39)
    }
    val labelColor = if (emphasized) {
        MaterialTheme.colorScheme.primary
    } else {
        Color(0xFF4A3D39)
    }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = badgeBg,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                text = label,
                color = labelColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchLaunchCard(
    query: String,
    matchCount: Int,
    onLaunchFeed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onLaunchFeed,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (matchCount > 0) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.SwipeVertical,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (matchCount > 0) {
                        "Scroll recipes with \"$query\""
                    } else {
                        "No recipes contain \"$query\""
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (matchCount == 1) {
                        "1 matching recipe — tap to open feed"
                    } else {
                        "$matchCount matching recipes — tap to open feed"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Outlined.PlayArrow,
                contentDescription = "Open feed",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ExploreQuickPill(
    label: String,
    count: Int,
    icon: ImageVector,
    iconTint: Color,
    backgroundBrush: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundScanState: BackgroundScanQueueState? = null,
) {
    val isScanning = backgroundScanState?.isWorking == true
    val animatedProgress by animateFloatAsState(
        targetValue = backgroundScanState?.progressFraction ?: 0f,
        animationSpec = tween(durationMillis = 300),
        label = "unorganizedPillProgress",
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(backgroundBrush),
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = if (isScanning) 1.5.dp else 1.dp,
            color = if (isScanning) Color(0xFF34A853).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.7f),
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isScanning) Color(0xFF1E8E3E) else iconTint,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        color = Color(0xFF261D1A),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isScanning) {
                        val state = backgroundScanState
                        val total = state.totalInBatch.coerceAtLeast(state.activeCount)
                        Text(
                            text = if (total > 1) {
                                "Scanning ${state.finishedCount}/$total..."
                            } else {
                                "Scanning..."
                            },
                            color = Color(0xFF1E8E3E),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (count > 0) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = count.toString(),
                            color = Color(0xFF261D1A),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (isScanning) {
                val state = backgroundScanState
                if (state.finishedCount > 0) {
                    LinearProgressIndicator(
                        progress = { animatedProgress.coerceIn(0.06f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp),
                        color = Color(0xFF34A853),
                        trackColor = Color(0xFF34A853).copy(alpha = 0.16f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp),
                        color = Color(0xFF34A853),
                        trackColor = Color(0xFF34A853).copy(alpha = 0.16f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecipeGroupCard(
    group: RecipeGroup,
    gridIndex: Int,
    boxSize: BoxSize,
    isDragging: Boolean,
    isHoveringDelete: Boolean = false,
    onClick: () -> Unit,
) {
    val columns = boxSize.libraryColumns
    val tileBrush = remember(gridIndex, columns) {
        flowingPastelBrushForGrid(gridIndex, columns)
    }
    val cornerRadius = when (boxSize) {
        BoxSize.SMALL -> 22.dp
        BoxSize.MEDIUM -> 26.dp
        BoxSize.LARGE -> 28.dp
    }
    val aspectRatio = when (boxSize) {
        BoxSize.SMALL, BoxSize.MEDIUM -> 1f
        BoxSize.LARGE -> 1.75f
    }
    val contentPadding = when (boxSize) {
        BoxSize.SMALL -> 10.dp
        BoxSize.MEDIUM -> 16.dp
        BoxSize.LARGE -> 22.dp
    }
    val titleStyle = when (boxSize) {
        BoxSize.SMALL -> MaterialTheme.typography.titleMedium
        BoxSize.MEDIUM -> MaterialTheme.typography.headlineSmall
        BoxSize.LARGE -> MaterialTheme.typography.headlineMedium
    }

    val shape = RoundedCornerShape(cornerRadius)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (isDragging) 14.dp else 0.dp,
        ),
        border = when {
            isHoveringDelete -> BorderStroke(2.5.dp, Color(0xFFD9383A))
            isDragging -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            else -> BorderStroke(1.dp, Color.White.copy(alpha = 0.68f))
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(tileBrush)
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = group.name,
                color = Color(0xFF261D1A),
                style = titleStyle,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
