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
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Share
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.docs.OnlineRecipeDownloader
import com.recipesnap.app.data.docs.RecipeDocxExporter
import com.recipesnap.app.data.docs.RecipeDocxStorage
import com.recipesnap.app.data.local.BoxSize
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.local.MeasurementSystem
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.scanner.OnDeviceAiStatus
import com.recipesnap.app.data.scanner.OnDeviceRecipeScanner
import com.recipesnap.app.data.scanner.ocr.HandwritingPackManager
import com.recipesnap.app.data.scanner.ocr.HandwritingPackStatus
import com.recipesnap.app.ui.components.flowingPastelBrushForList
import com.recipesnap.app.ui.qr.ShareRecipeDockSheet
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

    var downloadExpanded by rememberSaveable { mutableStateOf(false) }
    var uploadExpanded by rememberSaveable { mutableStateOf(false) }
    var showShareDockSheet by rememberSaveable { mutableStateOf(false) }
    var showOnlineLinkDialog by rememberSaveable { mutableStateOf(false) }
    var onlineLinkText by rememberSaveable { mutableStateOf("") }
    var isDownloadingLink by remember { mutableStateOf(false) }
    var isExportingDocx by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val exportCategoriesCount = remember(allRecipes, groupPrefs) {
        RecipeFilter.buildGroups(
            recipes = allRecipes,
            customGroups = groupPrefs.customGroups,
            preferredOrder = groupPrefs.groupOrder,
            includeUncategorized = true,
        ).size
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
        // Section 1: Download (Online Download from Docs / Dropbox / Drive, QR, Offline Packs)
        ExpandableSettingsSection(
            title = "Download",
            subtitle = "Online (Docs, Drive, Dropbox), QR & offline packs",
            icon = Icons.Outlined.CloudDownload,
            expanded = downloadExpanded,
            isBusy = isDownloadingLink || handwritingStatus is HandwritingPackStatus.Downloading,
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
                    subtitle = "Paste a Google Docs, Dropbox, or Drive share link",
                    onClick = { showOnlineLinkDialog = true },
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

        // Section 2: Upload (Export to Drive / Dropbox / Docs / Files, Share QR)
        val rNoun = if (allRecipes.size == 1) "recipe" else "recipes"
        val cNoun = if (exportCategoriesCount == 1) "category" else "categories"
        ExpandableSettingsSection(
            title = "Upload",
            subtitle = "${allRecipes.size} $rNoun across $exportCategoriesCount $cNoun • Docs, Drive, Dropbox & QR",
            icon = Icons.Outlined.CloudUpload,
            expanded = uploadExpanded,
            isBusy = isExportingDocx,
            brush = remember { flowingPastelBrushForList(2) },
            cardShape = cardShape,
            cardBorder = cardBorder,
            onToggle = { uploadExpanded = !uploadExpanded },
        ) {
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
