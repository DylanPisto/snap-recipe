package com.recipesnap.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.data.RecipeRepository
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
import com.recipesnap.app.ui.web.CookbookWebServerSheet
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val IMPORT_DOC_MIME_TYPES = arrayOf(
    "application/vnd.google-apps.document",
    RecipeDocxExporter.DOCX_MIME_TYPE,
    "application/pdf",
    "text/plain",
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
    var showShareDockSheet by rememberSaveable { mutableStateOf(false) }
    var showWebServerSheet by rememberSaveable { mutableStateOf(false) }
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
                    "Saved ${summary.recipeCount} $rNoun across ${summary.categoryCount} $cNoun to Docs (.docx)"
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

    if (showWebServerSheet) {
        CookbookWebServerSheet(
            repository = repository,
            exploreGroupStore = exploreGroupStore,
            measurementPrefs = measurementPrefs,
            onDismiss = { showWebServerSheet = false },
            onCopiedLink = {
                scope.launch {
                    snackbarHostState.showSnackbar("Website link copied")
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
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Card 0: Gemini Nano On-Device AI
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(remember { flowingPastelBrushForList(0) }),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = cardBorder,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.78f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (aiStatus is OnDeviceAiStatus.Checking || aiStatus is OnDeviceAiStatus.GeminiNanoDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Gemini Nano",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF261D1A),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.72f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                        tint = Color(0xFF2E5B3A),
                                    )
                                    val statusText = when (val s = aiStatus) {
                                        OnDeviceAiStatus.GeminiNanoReady -> "On-Device Active"
                                        OnDeviceAiStatus.GeminiNanoDownloadable -> "Ready to Enable"
                                        is OnDeviceAiStatus.GeminiNanoDownloading ->
                                            s.progressPercent?.let { "$it%" } ?: "Downloading"
                                        OnDeviceAiStatus.Checking -> "Checking"
                                        OnDeviceAiStatus.SmartOfflineReady -> "On-Device Ready"
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF2E5B3A),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Runs silently right on your phone with zero API keys, zero accounts, and zero cloud uploads.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF4A3D39),
                        )
                    }
                }

                if (aiStatus is OnDeviceAiStatus.GeminiNanoDownloadable) {
                    Button(
                        onClick = {
                            scope.launch {
                                val result = onDeviceScanner.downloadGeminiNanoIfSupported()
                                val msg = if (result is OnDeviceAiStatus.GeminiNanoReady) {
                                    "Gemini Nano is now active on-device"
                                } else {
                                    "On-device scanning is active"
                                }
                                snackbarHostState.showSnackbar(msg)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Enable Free Gemini Nano",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Card 0.5: Offline OCR & Handwriting Pack (PaddleOCR v5 + optional TrOCR)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(remember { flowingPastelBrushForList(4) }),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = cardBorder,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.78f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (handwritingStatus is HandwritingPackStatus.Downloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Draw,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Handwriting OCR",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF261D1A),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.72f),
                            ) {
                                val badgeText = when (val s = handwritingStatus) {
                                    is HandwritingPackStatus.Ready -> "TrOCR Ready"
                                    is HandwritingPackStatus.Downloading -> "${s.progressPercent}%"
                                    is HandwritingPackStatus.Error -> "Retry"
                                    HandwritingPackStatus.NotInstalled ->
                                        if (paddleAvailable) "PaddleOCR Built-in" else "Standard OCR"
                                }
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF2E5B3A),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        val subtitle = when (val s = handwritingStatus) {
                            is HandwritingPackStatus.Ready -> String.format(
                                Locale.US,
                                "PaddleOCR v5 (built-in) + TrOCR Handwriting Pack (%.0f MB) active offline for cursive cards and varied photo layouts.",
                                s.sizeMb,
                            )
                            is HandwritingPackStatus.Downloading -> String.format(
                                Locale.US,
                                "Downloading %s (%.1f / %.1f MB)...",
                                s.currentFileLabel,
                                s.downloadedMb,
                                s.totalMb,
                            )
                            is HandwritingPackStatus.Error -> s.message
                            HandwritingPackStatus.NotInstalled ->
                                "PaddleOCR v5 is baked in for cards & cookbook photos. Download the optional TrOCR pack (~${HandwritingPackManager.APPROX_PACK_SIZE_MB} MB) for cursive handwriting."
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF4A3D39),
                        )
                    }
                }

                when (val s = handwritingStatus) {
                    is HandwritingPackStatus.Downloading -> {
                        LinearProgressIndicator(
                            progress = { (s.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                    }

                    is HandwritingPackStatus.Ready -> {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    onDeviceScanner.removeHandwritingPack()
                                    snackbarHostState.showSnackbar("Handwriting Pack removed")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Remove Handwriting Pack")
                        }
                    }

                    HandwritingPackStatus.NotInstalled, is HandwritingPackStatus.Error -> {
                        Button(
                            onClick = {
                                scope.launch {
                                    val result = onDeviceScanner.downloadHandwritingPack()
                                    val msg = when (result) {
                                        is HandwritingPackStatus.Ready ->
                                            "TrOCR Handwriting Pack installed and active offline"
                                        is HandwritingPackStatus.Error -> result.message
                                        else -> "Handwriting Pack updated"
                                    }
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (s is HandwritingPackStatus.Error) {
                                    "Retry Handwriting Pack (~${HandwritingPackManager.APPROX_PACK_SIZE_MB} MB)"
                                } else {
                                    "Download Handwriting Pack (~${HandwritingPackManager.APPROX_PACK_SIZE_MB} MB)"
                                },
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        // Card 1: Measurements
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
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Straighten,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = Color(0xFF261D1A),
                        )
                    }
                    Column {
                        Text(
                            text = "Measurements",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF261D1A),
                        )
                        Text(
                            text = "Automatically converts ingredients & oven temps",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF4A3D39),
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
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
            }
        }

        // Card 2: Box Size
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(remember { flowingPastelBrushForList(2) }),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = cardBorder,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GridView,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = Color(0xFF261D1A),
                        )
                    }
                    Column {
                        Text(
                            text = "Box Size",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF261D1A),
                        )
                        Text(
                            text = "Scale group tiles & recipe boxes in The Library",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF4A3D39),
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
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
                            subtitle = "3 per row",
                            selected = boxSize == BoxSize.SMALL,
                            onClick = { measurementPrefs.setBoxSize(BoxSize.SMALL) },
                            modifier = Modifier.weight(1f),
                        )
                        MeasurementTabOption(
                            title = "Medium",
                            subtitle = "2 per row",
                            selected = boxSize == BoxSize.MEDIUM,
                            onClick = { measurementPrefs.setBoxSize(BoxSize.MEDIUM) },
                            modifier = Modifier.weight(1f),
                        )
                        MeasurementTabOption(
                            title = "Large",
                            subtitle = "1 per row",
                            selected = boxSize == BoxSize.LARGE,
                            onClick = { measurementPrefs.setBoxSize(BoxSize.LARGE) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Card 3: Recipe Dock QR
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(remember { flowingPastelBrushForList(3) }),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = cardBorder,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = Color(0xFF261D1A),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Recipe Dock QR",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF261D1A),
                        )
                        Text(
                            text = "Grab recipes straight off someone else's phone — no accounts, no cloud.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF4A3D39),
                        )
                    }
                }

                Button(
                    onClick = onOpenQrScanner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(15.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Scan Someone's Recipe Dock",
                        fontWeight = FontWeight.Bold,
                    )
                }

                OutlinedButton(
                    onClick = { showShareDockSheet = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(15.dp),
                    border = BorderStroke(1.dp, Color(0xFF261D1A).copy(alpha = 0.22f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QrCode2,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                        tint = Color(0xFF261D1A),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Share My Recipe Dock (${allRecipes.size})",
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF261D1A),
                    )
                }
            }
        }

        // Card 3.5: Export & Import Google Docs / Word Cookbook (.docx)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(remember { flowingPastelBrushForList(2) }),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = cardBorder,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.78f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isExportingDocx) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Cookbook Website & Docs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF261D1A),
                        )
                        val rNoun = if (allRecipes.size == 1) "recipe" else "recipes"
                        val cNoun = if (exportCategoriesCount == 1) "category" else "categories"
                        Text(
                            text = "${allRecipes.size} $rNoun across $exportCategoriesCount $cNoun. Open on any browser via QR (no account!) or export editable Google Docs (.docx).",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF4A3D39),
                        )
                    }
                }

                Button(
                    onClick = { showWebServerSheet = true },
                    enabled = !isExportingDocx,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(15.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Open Cookbook Website (QR)",
                        fontWeight = FontWeight.Bold,
                    )
                }

                OutlinedButton(
                    onClick = {
                        createDocxLauncher.launch(RecipeDocxStorage.defaultCookbookFileName())
                    },
                    enabled = !isExportingDocx && allRecipes.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(15.dp),
                    border = BorderStroke(1.dp, Color(0xFF261D1A).copy(alpha = 0.22f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                        tint = Color(0xFF261D1A),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Save to Google Drive / Files (.docx)",
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF261D1A),
                    )
                }

                OutlinedButton(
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
                    enabled = !isExportingDocx && allRecipes.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(15.dp),
                    border = BorderStroke(1.dp, Color(0xFF261D1A).copy(alpha = 0.22f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                        tint = Color(0xFF261D1A),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Share to Google Docs / Word",
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF261D1A),
                    )
                }

                if (onImportDocUri != null) {
                    OutlinedButton(
                        onClick = { importDocLauncher.launch(IMPORT_DOC_MIME_TYPES) },
                        enabled = !isExportingDocx,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(15.dp),
                        border = BorderStroke(1.dp, Color(0xFF261D1A).copy(alpha = 0.22f)),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = Color(0xFF261D1A),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Import Cookbook from Docs / Drive",
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF261D1A),
                        )
                    }
                }
            }
        }

        // Card 4: Stored Only on Your Phone
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(remember { flowingPastelBrushForList(4) }),
            shape = cardShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = cardBorder,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                        tint = Color(0xFF261D1A),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Stored Only on Your Phone",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF261D1A),
                    )
                    val noun = if (allRecipes.size == 1) "recipe" else "recipes"
                    Text(
                        text = "${allRecipes.size} $noun saved locally • No accounts, no cloud sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF4A3D39),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(bottomSpacing))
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
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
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
