package com.recipesnap.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.backup.AutoBackupManager
import com.recipesnap.app.data.backup.AutoBackupState
import com.recipesnap.app.data.docs.OnlineRecipeDownloader
import com.recipesnap.app.data.docs.RecipeDocxExporter
import com.recipesnap.app.data.docs.RecipeDocxStorage
import com.recipesnap.app.data.legal.LegalDocumentType
import com.recipesnap.app.data.local.BoxSize
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.local.LegalConsentStore
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.local.MeasurementSystem
import com.recipesnap.app.data.local.SafetyComplianceState
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.scanner.OnDeviceAiStatus
import com.recipesnap.app.data.scanner.OnDeviceRecipeScanner
import com.recipesnap.app.data.scanner.ocr.HandwritingPackManager
import com.recipesnap.app.data.scanner.ocr.HandwritingPackStatus
import com.recipesnap.app.ui.components.flowingPastelBrushForList
import com.recipesnap.app.ui.legal.LegalDocumentDialog
import com.recipesnap.app.ui.qr.ShareRecipeDockSheet
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ONLINE_IMPORT_MIME_TYPES = arrayOf(
    "application/vnd.google-apps.document",
    RecipeDocxExporter.DOCX_MIME_TYPE,
    "application/pdf",
    "text/plain",
    "text/markdown",
    "image/*",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onDeviceScanner: OnDeviceRecipeScanner,
    measurementPrefs: MeasurementPreferencesStore,
    exploreGroupStore: ExploreGroupStore,
    repository: RecipeRepository,
    autoBackupManager: AutoBackupManager? = null,
    legalConsentStore: LegalConsentStore? = null,
    onOpenQrScanner: () -> Unit,
    onImportDocUri: ((Uri) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        SettingsContent(
            onDeviceScanner = onDeviceScanner,
            measurementPrefs = measurementPrefs,
            exploreGroupStore = exploreGroupStore,
            repository = repository,
            autoBackupManager = autoBackupManager,
            legalConsentStore = legalConsentStore,
            onOpenQrScanner = onOpenQrScanner,
            onImportDocUri = onImportDocUri,
            snackbarHostState = snackbarHostState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}

@Composable
fun SettingsContent(
    onDeviceScanner: OnDeviceRecipeScanner,
    measurementPrefs: MeasurementPreferencesStore,
    exploreGroupStore: ExploreGroupStore,
    repository: RecipeRepository,
    onOpenQrScanner: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    autoBackupManager: AutoBackupManager? = null,
    legalConsentStore: LegalConsentStore? = null,
    onImportDocUri: ((Uri) -> Unit)? = null,
    bottomSpacing: Dp = 28.dp,
    paintBackground: Boolean = true,
) {
    val context = LocalContext.current
    val aiStatus by onDeviceScanner.aiStatus.collectAsStateWithLifecycle()
    val handwritingStatus by onDeviceScanner.handwritingPackStatus.collectAsStateWithLifecycle()
    val paddleAvailable = remember(onDeviceScanner) { onDeviceScanner.isPaddleOcrAvailable() }
    val unitSystem by measurementPrefs.unitSystem.collectAsStateWithLifecycle()
    val boxSize by measurementPrefs.boxSize.collectAsStateWithLifecycle()
    val groupPrefs by exploreGroupStore.state.collectAsStateWithLifecycle()
    val allRecipes by repository.observeRecipes().collectAsStateWithLifecycle(initialValue = emptyList())
    val backupState = autoBackupManager?.state?.collectAsStateWithLifecycle()?.value
        ?: AutoBackupState()
    val safetyState = legalConsentStore?.state?.collectAsStateWithLifecycle()?.value
        ?: SafetyComplianceState()

    var downloadExpanded by rememberSaveable { mutableStateOf(false) }
    var uploadExpanded by rememberSaveable { mutableStateOf(false) }
    var safetyExpanded by rememberSaveable { mutableStateOf(false) }
    var showShareDockSheet by rememberSaveable { mutableStateOf(false) }
    var showOnlineLinkDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteAllDialog by rememberSaveable { mutableStateOf(false) }
    var openLegalDocument by remember { mutableStateOf<LegalDocumentType?>(null) }
    var onlineLinkText by rememberSaveable { mutableStateOf("") }
    var isDownloadingLink by remember { mutableStateOf(false) }
    var isExportingDocx by remember { mutableStateOf(false) }
    var isRestoringBackup by remember { mutableStateOf(false) }
    var isWipingData by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val exportCategoriesCount = remember(allRecipes, groupPrefs) {
        RecipeFilter.buildGroups(
            recipes = allRecipes,
            customGroups = groupPrefs.customGroups,
            preferredOrder = groupPrefs.groupOrder,
            includeUncategorized = true,
        ).size
    }

    val pickBackupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null || autoBackupManager == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = autoBackupManager.setBackupFolder(treeUri)
            if (result.success) {
                val rNoun = if (result.recipeCount == 1) "recipe" else "recipes"
                val sizeLabel = AutoBackupManager.formatByteSize(result.sizeBytes)
                snackbarHostState.showSnackbar(
                    "Auto-backup ON • Saved ${result.recipeCount} $rNoun ($sizeLabel)"
                )
            } else {
                snackbarHostState.showSnackbar(
                    result.errorMessage ?: "Couldn't write backup to that folder."
                )
            }
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { backupUri ->
        if (backupUri == null || autoBackupManager == null) return@rememberLauncherForActivityResult
        scope.launch {
            isRestoringBackup = true
            try {
                val result = autoBackupManager.restoreFromBackupUri(backupUri)
                val msg = when {
                    result.restoredCount > 0 && result.skippedDuplicates > 0 ->
                        "Restored ${result.restoredCount} recipes (${result.skippedDuplicates} already saved)"
                    result.restoredCount > 0 -> {
                        val noun = if (result.restoredCount == 1) "recipe" else "recipes"
                        "Restored ${result.restoredCount} $noun from backup"
                    }
                    result.totalInBackup > 0 ->
                        "All ${result.totalInBackup} recipes from that backup are already on your phone"
                    else -> "That backup file had no recipes."
                }
                snackbarHostState.showSnackbar(msg)
            } catch (t: Throwable) {
                snackbarHostState.showSnackbar(
                    t.localizedMessage ?: "Couldn't read that backup file."
                )
            } finally {
                isRestoringBackup = false
            }
        }
    }

    val createDocxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(RecipeDocxExporter.DOCX_MIME_TYPE),
    ) { targetUri ->
        if (targetUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isExportingDocx = true
            try {
                val summary = withContext(Dispatchers.IO) {
                    RecipeDocxExporter.exportToDocx(
                        recipes = allRecipes,
                        customGroups = groupPrefs.customGroups,
                        preferredOrder = groupPrefs.groupOrder,
                    )
                }
                RecipeDocxStorage.writeBytesToUri(context, targetUri, summary.bytes)
                val rNoun = if (summary.recipeCount == 1) "recipe" else "recipes"
                val cNoun = if (summary.categoryCount == 1) "category" else "categories"
                snackbarHostState.showSnackbar(
                    "Saved ${summary.recipeCount} $rNoun across ${summary.categoryCount} $cNoun (.docx)"
                )
            } catch (t: Throwable) {
                snackbarHostState.showSnackbar(
                    t.localizedMessage ?: "Couldn't save cookbook document. Please try again."
                )
            } finally {
                isExportingDocx = false
            }
        }
    }

    val importDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onImportDocUri?.invoke(uri)
        }
    }

    LaunchedEffect(Unit) {
        onDeviceScanner.refreshOnDeviceStatus()
    }

    openLegalDocument?.let { docType ->
        LegalDocumentDialog(
            documentType = docType,
            onDismiss = { openLegalDocument = null },
        )
    }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { if (!isWipingData) showDeleteAllDialog = false },
            title = { Text("Delete all data on this phone?") },
            text = {
                Text(
                    "This permanently deletes all ${allRecipes.size} saved recipes, scanned photos, custom groups, and clears your Auto-Backup folder link. Any backup files already saved in your external folder won't be touched."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isWipingData,
                    onClick = {
                        scope.launch {
                            isWipingData = true
                            try {
                                repository.deleteAllRecipes()
                                exploreGroupStore.clearAll()
                                autoBackupManager?.clearBackupFolder()
                                showDeleteAllDialog = false
                                snackbarHostState.showSnackbar("All local recipes, photos, and groups deleted")
                            } finally {
                                isWipingData = false
                            }
                        }
                    },
                ) {
                    Text(
                        text = if (isWipingData) "Deleting..." else "Delete Everything",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isWipingData,
                    onClick = { showDeleteAllDialog = false },
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showShareDockSheet) {
        ShareRecipeDockSheet(
            allRecipes = allRecipes,
            onDismiss = { showShareDockSheet = false },
        )
    }

    if (showOnlineLinkDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isDownloadingLink) {
                    showOnlineLinkDialog = false
                }
            },
            title = { Text("Online Download") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a Google Docs, Google Drive, or Dropbox link to download and import recipes directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = onlineLinkText,
                        onValueChange = { onlineLinkText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Docs, Drive, or Dropbox link") },
                        placeholder = { Text("https://docs.google.com/document/d/...") },
                        singleLine = true,
                        enabled = !isDownloadingLink,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = onlineLinkText.trim().isNotEmpty() && !isDownloadingLink,
                    onClick = {
                        val url = onlineLinkText.trim()
                        scope.launch {
                            isDownloadingLink = true
                            val result = OnlineRecipeDownloader.downloadToCache(context, url)
                            isDownloadingLink = false
                            result.onSuccess { downloaded ->
                                onlineLinkText = ""
                                showOnlineLinkDialog = false
                                onImportDocUri?.invoke(downloaded.uri)
                            }.onFailure { err ->
                                showOnlineLinkDialog = false
                                snackbarHostState.showSnackbar(
                                    err.localizedMessage ?: "Couldn't download from that link."
                                )
                            }
                        }
                    },
                ) {
                    if (isDownloadingLink) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text("Download", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDownloadingLink,
                    onClick = { showOnlineLinkDialog = false },
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val cardShape = RoundedCornerShape(22.dp)
    val cardBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.72f))
    val containerModifier = if (paintBackground) {
        modifier.background(MaterialTheme.colorScheme.background)
    } else {
        modifier
    }

    Column(
        modifier = containerModifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Section 1: Download (Online Download from Docs / Dropbox / Drive, Backup Restore, QR, Offline Packs)
        ExpandableSettingsSection(
            title = "Download",
            subtitle = "Online (Docs, Drive, Dropbox), backup restore & QR",
            icon = Icons.Outlined.CloudDownload,
            expanded = downloadExpanded,
            isBusy = isDownloadingLink || isRestoringBackup || handwritingStatus is HandwritingPackStatus.Downloading,
            brush = remember { flowingPastelBrushForList(0) },
            cardShape = cardShape,
            cardBorder = cardBorder,
            onToggle = { downloadExpanded = !downloadExpanded },
        ) {
            SubsectionLabel("Online Download")

            if (onImportDocUri != null) {
                SettingsActionRow(
                    icon = Icons.Outlined.FolderOpen,
                    title = "From Docs, Drive or Dropbox",
                    subtitle = "Browse Google Drive, Dropbox, Docs, PDF, DOCX, or photos",
                    onClick = { importDocLauncher.launch(ONLINE_IMPORT_MIME_TYPES) },
                )

                SettingsActionRow(
                    icon = Icons.Outlined.Link,
                    title = "From Online Link",
                    subtitle = if (safetyState.allowOnlineLinkDownloads) {
                        "Paste an HTTPS Google Docs, Dropbox, or Drive share link"
                    } else {
                        "Disabled in Privacy, Safety & Legal below"
                    },
                    enabled = safetyState.allowOnlineLinkDownloads,
                    onClick = { showOnlineLinkDialog = true },
                )
            }

            if (autoBackupManager != null) {
                SubsectionLabel("Restore Backup")

                SettingsActionRow(
                    icon = Icons.Outlined.Restore,
                    title = if (isRestoringBackup) "Restoring backup..." else "Restore from Auto-Backup",
                    subtitle = "Pick a .snaprecipe backup file — merges recipes & groups safely",
                    enabled = !isRestoringBackup,
                    onClick = { restoreBackupLauncher.launch(arrayOf("*/*")) },
                )
            }

            SubsectionLabel("From Another Phone")

            SettingsActionRow(
                icon = Icons.Outlined.QrCodeScanner,
                title = "Scan Recipe Dock QR",
                subtitle = "Import recipes straight off someone else's phone",
                onClick = onOpenQrScanner,
            )

            SubsectionLabel("Offline Scanner Packs")

            // Compact Handwriting OCR Pack row
            val handwritingBadge = when (val s = handwritingStatus) {
                is HandwritingPackStatus.Ready -> String.format(Locale.US, "Active • %.0f MB", s.sizeMb)
                is HandwritingPackStatus.Downloading -> "${s.progressPercent}%"
                is HandwritingPackStatus.Error -> "Retry"
                HandwritingPackStatus.NotInstalled ->
                    if (paddleAvailable) "Built-in • +${HandwritingPackManager.APPROX_PACK_SIZE_MB} MB cursive" else "Optional"
            }

            when (val s = handwritingStatus) {
                is HandwritingPackStatus.Downloading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.56f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "Downloading %s (%.1f / %.1f MB)...",
                                s.currentFileLabel,
                                s.downloadedMb,
                                s.totalMb,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF261D1A),
                        )
                        LinearProgressIndicator(
                            progress = { (s.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                    }
                }

                is HandwritingPackStatus.Ready -> {
                    SettingsActionRow(
                        icon = Icons.Outlined.DeleteOutline,
                        title = "Handwriting OCR Pack",
                        subtitle = "$handwritingBadge • Tap to remove",
                        onClick = {
                            scope.launch {
                                onDeviceScanner.removeHandwritingPack()
                                snackbarHostState.showSnackbar("Handwriting Pack removed")
                            }
                        },
                    )
                }

                HandwritingPackStatus.NotInstalled, is HandwritingPackStatus.Error -> {
                    SettingsActionRow(
                        icon = Icons.Outlined.Draw,
                        title = "Cursive Handwriting Pack",
                        subtitle = if (s is HandwritingPackStatus.Error) {
                            s.message
                        } else {
                            "$handwritingBadge • Tap to download offline TrOCR"
                        },
                        onClick = {
                            scope.launch {
                                val result = onDeviceScanner.downloadHandwritingPack()
                                val msg = when (result) {
                                    is HandwritingPackStatus.Ready ->
                                        "TrOCR Handwriting Pack installed offline"
                                    is HandwritingPackStatus.Error -> result.message
                                    else -> "Handwriting Pack updated"
                                }
                                snackbarHostState.showSnackbar(msg)
                            }
                        },
                    )
                }
            }

            // Compact Gemini Nano row (only interactive if downloadable)
            val nanoSubtitle = when (val s = aiStatus) {
                OnDeviceAiStatus.GeminiNanoReady -> "On-device AI active"
                OnDeviceAiStatus.GeminiNanoDownloadable -> "Tap to enable free on-device Gemini Nano"
                is OnDeviceAiStatus.GeminiNanoDownloading ->
                    "Downloading (${s.progressPercent ?: 0}%)..."
                OnDeviceAiStatus.Checking -> "Checking on-device AI..."
                OnDeviceAiStatus.SmartOfflineReady -> "Built-in offline parser active"
            }
            SettingsActionRow(
                icon = if (aiStatus is OnDeviceAiStatus.GeminiNanoDownloadable) {
                    Icons.Outlined.Download
                } else {
                    Icons.Outlined.AutoAwesome
                },
                title = "On-Device AI",
                subtitle = nanoSubtitle,
                enabled = aiStatus is OnDeviceAiStatus.GeminiNanoDownloadable,
                onClick = {
                    if (aiStatus is OnDeviceAiStatus.GeminiNanoDownloadable) {
                        scope.launch {
                            val result = onDeviceScanner.downloadGeminiNanoIfSupported()
                            val msg = if (result is OnDeviceAiStatus.GeminiNanoReady) {
                                "Gemini Nano is now active on-device"
                            } else {
                                "On-device scanning is active"
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                },
            )
        }

        // Section 2: Upload (Auto-Backup, Export to Drive / Dropbox / Docs / Files, Share QR)
        val rNoun = if (allRecipes.size == 1) "recipe" else "recipes"
        val cNoun = if (exportCategoriesCount == 1) "category" else "categories"
        val uploadSubtitle = if (backupState.enabled && backupState.isConfigured) {
            "Auto-backup ON • ${allRecipes.size} $rNoun across $exportCategoriesCount $cNoun"
        } else {
            "${allRecipes.size} $rNoun across $exportCategoriesCount $cNoun • Auto-backup, Docs & QR"
        }
        ExpandableSettingsSection(
            title = "Upload",
            subtitle = uploadSubtitle,
            icon = Icons.Outlined.CloudUpload,
            expanded = uploadExpanded,
            isBusy = isExportingDocx || backupState.isBackingUp,
            brush = remember { flowingPastelBrushForList(2) },
            cardShape = cardShape,
            cardBorder = cardBorder,
            onToggle = { uploadExpanded = !uploadExpanded },
        ) {
            if (autoBackupManager != null) {
                SubsectionLabel("Auto-Backup (Text & Groups)")

                if (!backupState.isConfigured) {
                    SettingsActionRow(
                        icon = Icons.Outlined.Backup,
                        title = "Turn On Folder Auto-Backup",
                        subtitle = "Pick a folder (Documents, SD card, or Drive-synced) — saves automatically on every change",
                        onClick = { pickBackupFolderLauncher.launch(null) },
                    )
                } else {
                    AutoBackupStatusCard(
                        state = backupState,
                        onToggleEnabled = { autoBackupManager.setEnabled(it) },
                        onBackupNow = {
                            scope.launch {
                                val res = autoBackupManager.runBackupNow(force = true)
                                if (res.success) {
                                    val countNoun = if (res.recipeCount == 1) "recipe" else "recipes"
                                    val size = AutoBackupManager.formatByteSize(res.sizeBytes)
                                    snackbarHostState.showSnackbar("Backed up ${res.recipeCount} $countNoun ($size)")
                                } else {
                                    snackbarHostState.showSnackbar(
                                        res.errorMessage ?: "Couldn't save backup."
                                    )
                                }
                            }
                        },
                        onChangeFolder = { pickBackupFolderLauncher.launch(null) },
                    )
                }

                Text(
                    text = "Android Cloud Backup also protects your recipe text automatically (~3–5 MB per 10,000 recipes).",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF5D4B43),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            SubsectionLabel("Cookbook Document (.docx)")

            SettingsActionRow(
                icon = Icons.Outlined.CloudUpload,
                title = "Save to Drive, Dropbox or Files",
                subtitle = "Grouped by category with Google Docs outline headings",
                enabled = !isExportingDocx && allRecipes.isNotEmpty(),
                onClick = {
                    createDocxLauncher.launch(RecipeDocxStorage.defaultCookbookFileName())
                },
            )

            SettingsActionRow(
                icon = Icons.Outlined.Share,
                title = "Share to Docs, Dropbox or Word",
                subtitle = "Send your editable .docx cookbook to another app",
                enabled = !isExportingDocx && allRecipes.isNotEmpty(),
                onClick = {
                    scope.launch {
                        isExportingDocx = true
                        try {
                            val summary = withContext(Dispatchers.IO) {
                                RecipeDocxExporter.exportToDocx(
                                    recipes = allRecipes,
                                    customGroups = groupPrefs.customGroups,
                                    preferredOrder = groupPrefs.groupOrder,
                                )
                            }
                            val uri = RecipeDocxStorage.writeShareableExportUri(
                                context = context,
                                bytes = summary.bytes,
                            )
                            val shareIntent = RecipeDocxStorage.buildShareToDocsIntent(
                                uri = uri,
                                recipeCount = summary.recipeCount,
                                categoryCount = summary.categoryCount,
                            )
                            context.startActivity(
                                Intent.createChooser(shareIntent, "Upload or Share Cookbook (.docx)")
                            )
                        } catch (t: Throwable) {
                            snackbarHostState.showSnackbar(
                                t.localizedMessage ?: "Couldn't prepare cookbook share file."
                            )
                        } finally {
                            isExportingDocx = false
                        }
                    }
                },
            )

            SubsectionLabel("Share to Another Phone")

            SettingsActionRow(
                icon = Icons.Outlined.QrCode2,
                title = "Share My Recipe Dock (QR)",
                subtitle = "Show a QR code for ${allRecipes.size} $rNoun — no accounts needed",
                onClick = { showShareDockSheet = true },
            )
        }

        // Section 3: Compact Display & Units card (Measurements + Box Size)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(remember { flowingPastelBrushForList(1) }),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = cardBorder,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Straighten,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = Color(0xFF261D1A),
                        )
                    }
                    Text(
                        text = "Measurements",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF261D1A),
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.56f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.75f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MeasurementTabOption(
                            title = "Metric",
                            subtitle = "g, ml, °C",
                            selected = unitSystem == MeasurementSystem.METRIC,
                            onClick = { measurementPrefs.setUnitSystem(MeasurementSystem.METRIC) },
                            modifier = Modifier.weight(1f),
                        )
                        MeasurementTabOption(
                            title = "Imperial",
                            subtitle = "oz, cups, °F",
                            selected = unitSystem == MeasurementSystem.IMPERIAL,
                            onClick = { measurementPrefs.setUnitSystem(MeasurementSystem.IMPERIAL) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.55f))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GridView,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = Color(0xFF261D1A),
                        )
                    }
                    Text(
                        text = "Library Box Size",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF261D1A),
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.56f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.75f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MeasurementTabOption(
                            title = "Small",
                            subtitle = "3 / row",
                            selected = boxSize == BoxSize.SMALL,
                            onClick = { measurementPrefs.setBoxSize(BoxSize.SMALL) },
                            modifier = Modifier.weight(1f),
                        )
                        MeasurementTabOption(
                            title = "Medium",
                            subtitle = "2 / row",
                            selected = boxSize == BoxSize.MEDIUM,
                            onClick = { measurementPrefs.setBoxSize(BoxSize.MEDIUM) },
                            modifier = Modifier.weight(1f),
                        )
                        MeasurementTabOption(
                            title = "Large",
                            subtitle = "1 / row",
                            selected = boxSize == BoxSize.LARGE,
                            onClick = { measurementPrefs.setBoxSize(BoxSize.LARGE) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Section 4: Privacy, Safety & Legal (EULA, Privacy Policy, Open-Source Licenses, Safety Switch, Wipe Data)
        ExpandableSettingsSection(
            title = "Privacy, Safety & Legal",
            subtitle = "EULA, Privacy Policy, safety switches & open-source notices",
            icon = Icons.Outlined.Shield,
            expanded = safetyExpanded,
            isBusy = isWipingData,
            brush = remember { flowingPastelBrushForList(3) },
            cardShape = cardShape,
            cardBorder = cardBorder,
            onToggle = { safetyExpanded = !safetyExpanded },
        ) {
            if (legalConsentStore != null) {
                SubsectionLabel("Network & Privacy Controls")

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.62f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.82f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = Color(0xFF261D1A),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Allow Online Link Downloads",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF261D1A),
                            )
                            Text(
                                text = if (safetyState.allowOnlineLinkDownloads) {
                                    "HTTPS-only • Local/private LAN links blocked"
                                } else {
                                    "Locked offline — pasted URL downloads disabled"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF5D4B43),
                            )
                        }
                        Switch(
                            checked = safetyState.allowOnlineLinkDownloads,
                            onCheckedChange = { legalConsentStore.setAllowOnlineLinkDownloads(it) },
                        )
                    }
                }
            }

            SubsectionLabel("Legal & Safety Notices")

            SettingsActionRow(
                icon = Icons.Outlined.Gavel,
                title = "End User License Agreement (EULA)",
                subtitle = "Includes OCR accuracy, allergen & food safety disclaimer",
                onClick = { openLegalDocument = LegalDocumentType.EULA },
            )

            SettingsActionRow(
                icon = Icons.Outlined.Shield,
                title = "Privacy Policy",
                subtitle = "Zero accounts, zero tracking, on-device storage",
                onClick = { openLegalDocument = LegalDocumentType.PRIVACY_POLICY },
            )

            SettingsActionRow(
                icon = Icons.Outlined.Description,
                title = "Open-Source & AI Licenses",
                subtitle = "PaddleOCR, TrOCR, ONNX Runtime, Jetpack, ZXing & ML Kit",
                onClick = { openLegalDocument = LegalDocumentType.OPEN_SOURCE_LICENSES },
            )

            SubsectionLabel("Your Data Control")

            SettingsActionRow(
                icon = Icons.Outlined.DeleteOutline,
                title = "Delete All My Data",
                subtitle = "Permanently wipe all recipes, photos & custom groups on this phone",
                enabled = !isWipingData,
                onClick = { showDeleteAllDialog = true },
            )
        }

        // Subtle local-only footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.PhoneAndroid,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = Color(0xFF6B5B55),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${allRecipes.size} $rNoun stored locally • No accounts, no cloud sync",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF6B5B55),
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(bottomSpacing))
    }
}

@Composable
private fun ExpandableSettingsSection(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    isBusy: Boolean,
    brush: Brush,
    cardShape: RoundedCornerShape,
    cardBorder: BorderStroke,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(brush),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = cardBorder,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.78f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(21.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF261D1A),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF4A3D39),
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = Color(0xFF4A3D39),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun SubsectionLabel(text: String) {
    Text(
        text = text.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF6B5B55),
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val contentAlpha = if (enabled) 1f else 0.5f
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.64f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF261D1A).copy(alpha = contentAlpha),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF4A3D39).copy(alpha = contentAlpha),
                )
            }
        }
    }
}

@Composable
private fun MeasurementTabOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val titleColor = if (selected) Color.White else Color(0xFF261D1A)
    val subtitleColor = if (selected) Color.White.copy(alpha = 0.85f) else Color(0xFF5D4B43)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = titleColor,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = subtitleColor,
            )
        }
    }
}

@Composable
private fun AutoBackupStatusCard(
    state: AutoBackupState,
    onToggleEnabled: (Boolean) -> Unit,
    onBackupNow: () -> Unit,
    onChangeFolder: () -> Unit,
) {
    val lastSavedText = remember(state.lastBackupAtMillis, state.lastBackupRecipeCount, state.lastBackupSizeBytes, state.isBackingUp, state.lastError) {
        when {
            state.isBackingUp -> "Saving backup..."
            !state.lastError.isNullOrBlank() -> state.lastError
            state.lastBackupAtMillis > 0L -> {
                val timeStr = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(state.lastBackupAtMillis))
                val rNoun = if (state.lastBackupRecipeCount == 1) "recipe" else "recipes"
                val size = AutoBackupManager.formatByteSize(state.lastBackupSizeBytes)
                "Last saved $timeStr • ${state.lastBackupRecipeCount} $rNoun ($size)"
            }
            else -> "Ready — saves automatically on every recipe change"
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.62f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.enabled) Color(0xFF34A853).copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Backup,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (state.enabled) Color(0xFF1E8E3E) else Color(0xFF5D4B43),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.folderLabel ?: "Backup folder",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF261D1A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = lastSavedText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!state.lastError.isNullOrBlank()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color(0xFF5D4B43)
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Switch(
                    checked = state.enabled,
                    onCheckedChange = onToggleEnabled,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = onBackupNow,
                    enabled = !state.isBackingUp,
                ) {
                    Text(
                        text = if (state.isBackingUp) "Backing up..." else "Back up now",
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = onChangeFolder,
                    enabled = !state.isBackingUp,
                ) {
                    Text("Change folder")
                }
            }
        }
    }
}

