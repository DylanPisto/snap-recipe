package com.recipesnap.app.ui.scan

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TipsAndUpdates
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.ScanAction
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.scanner.BatchRecipeImport
import com.recipesnap.app.data.scanner.OnDeviceRecipeScanner
import com.recipesnap.app.data.scanner.ocr.HandwritingPackManager
import com.recipesnap.app.data.scanner.ocr.HandwritingPackStatus
import kotlinx.coroutines.launch

private val SUPPORTED_DOC_MIME_TYPES = arrayOf(
    "application/vnd.google-apps.document",
    "application/pdf",
    "image/*",
    "text/plain",
    "text/markdown",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    viewModel: ScanViewModel,
    onDeviceScanner: OnDeviceRecipeScanner,
    initialAction: String?,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onRecipeScanned: (RecipeDraft) -> Unit,
    onRecipeAutoSaved: (Long) -> Unit = {},
    onBatchRecipesScanned: (BatchRecipeImport) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val handwritingStatus by onDeviceScanner.handwritingPackStatus.collectAsStateWithLifecycle()
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var initialActionConsumed by rememberSaveable { mutableStateOf(false) }
    val docScanner = remember { DocumentScannerHelper.buildClient(pageLimit = 5) }

    LaunchedEffect(uiState.lastScannedDraft) {
        val draft = uiState.lastScannedDraft
        if (draft != null) {
            viewModel.consumeScannedDraft()
            onRecipeScanned(draft)
        }
    }

    LaunchedEffect(uiState.lastAutoSavedRecipe) {
        val saved = uiState.lastAutoSavedRecipe
        if (saved != null) {
            viewModel.consumeAutoSavedRecipe()
            onRecipeAutoSaved(saved.recipeId)
        }
    }

    LaunchedEffect(uiState.lastScannedBatch) {
        val batch = uiState.lastScannedBatch
        if (batch != null) {
            viewModel.consumeScannedBatch()
            onBatchRecipesScanned(batch)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uriStr = pendingCameraUriString
        pendingCameraUriString = null
        if (success && uriStr != null) {
            viewModel.scanUri(Uri.parse(uriStr))
        }
    }

    val docScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pageUris = DocumentScannerHelper.extractPageUris(result.data)
            if (pageUris.isNotEmpty()) {
                val label = if (pageUris.size == 1) "scanned page" else "${pageUris.size} scanned pages"
                viewModel.scanImageUris(
                    uris = pageUris,
                    sourceLabel = label,
                    preferHandwriting = uiState.preferHandwriting,
                )
            }
        }
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.scanUri(uri)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.scanUri(uri)
        }
    }

    val launchCamera: () -> Unit = {
        val uri = viewModel.createTempCameraUri()
        pendingCameraUriString = uri.toString()
        takePictureLauncher.launch(uri)
    }

    val launchDocScanner: () -> Unit = {
        val activity = context as? Activity
        if (activity != null) {
            docScanner.getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    docScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                }
                .addOnFailureListener {
                    launchCamera()
                }
        } else {
            launchCamera()
        }
    }

    val launchPhotoPicker: () -> Unit = {
        pickPhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val launchDocPicker: () -> Unit = {
        openDocumentLauncher.launch(SUPPORTED_DOC_MIME_TYPES)
    }

    LaunchedEffect(initialAction) {
        if (!initialActionConsumed && initialAction != null) {
            initialActionConsumed = true
            when (initialAction) {
                ScanAction.CAMERA -> launchCamera()
                ScanAction.PICK_PHOTO -> launchPhotoPicker()
                ScanAction.UPLOAD_DOC -> launchDocPicker()
            }
        }
    }

    val isScanning = uiState.status is ScanUiStatus.Scanning || uiState.status is ScanUiStatus.SavedSuccess
    val handwritingPackReady = handwritingStatus is HandwritingPackStatus.Ready
    var lastOverlayState by remember { mutableStateOf<ScanUiStatus?>(null) }
    val currentOverlayState = when (val s = uiState.status) {
        is ScanUiStatus.Scanning, is ScanUiStatus.SavedSuccess -> s
        else -> null
    }
    if (currentOverlayState != null) {
        lastOverlayState = currentOverlayState
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Scan or Upload Recipe") },
                    navigationIcon = {
                        IconButton(onClick = onBack, enabled = !isScanning) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (val status = uiState.status) {
                    is ScanUiStatus.Warning -> {
                        FeedbackBanner(
                            title = "Couldn't find a recipe",
                            message = status.message,
                            isError = false,
                            onDismiss = viewModel::clearMessage,
                            onRetry = null
                        )
                    }

                    is ScanUiStatus.Error -> {
                        FeedbackBanner(
                            title = "Scan failed",
                            message = status.message,
                            isError = true,
                            onDismiss = viewModel::clearMessage,
                            onRetry = viewModel::retryLastScan
                        )
                    }

                    else -> Unit
                }

                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (handwritingPackReady) {
                                    "Offline PaddleOCR v5 + TrOCR Handwriting"
                                } else {
                                    "Offline PaddleOCR v5 + Gemini AI"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Text(
                            text = "Scan a card, photo, or doc",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = "Scanned recipes save straight to Unorganized so you can review or file them into a group whenever you like.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (handwritingPackReady) {
                            FilterChip(
                                selected = uiState.preferHandwriting,
                                onClick = { viewModel.setPreferHandwriting(!uiState.preferHandwriting) },
                                label = {
                                    Text(
                                        text = if (uiState.preferHandwriting) {
                                            "Handwriting boost: ON (TrOCR all lines)"
                                        } else {
                                            "Handwriting boost: Auto"
                                        },
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Draw,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        }

                        Spacer(Modifier.height(2.dp))

                        Button(
                            onClick = launchDocScanner,
                            enabled = !isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.DocumentScanner, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text("Scan Page / Handwritten Card")
                        }

                        FilledTonalButton(
                            onClick = launchPhotoPicker,
                            enabled = !isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text("Upload Photo or Screenshot")
                        }

                        OutlinedButton(
                            onClick = launchDocPicker,
                            enabled = !isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text("Upload from Docs (PDF, DOCX, TXT)")
                        }
                    }
                }

                if (!handwritingPackReady) {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Draw,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Scanning cursive handwriting?",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            when (val s = handwritingStatus) {
                                is HandwritingPackStatus.Downloading -> {
                                    Text(
                                        text = "Downloading ${s.currentFileLabel} (${s.progressPercent}%)...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LinearProgressIndicator(
                                        progress = { (s.progressPercent / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                    )
                                }
                                else -> {
                                    Text(
                                        text = "PaddleOCR v5 is built in for printed & neat notes. Download the optional offline TrOCR Handwriting Pack (~${HandwritingPackManager.APPROX_PACK_SIZE_MB} MB) for cursive family cards.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            scope.launch {
                                                onDeviceScanner.downloadHandwritingPack()
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Download Handwriting Pack")
                                    }
                                }
                            }
                        }
                    }
                }

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.TipsAndUpdates,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Tips for best scans",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "• Use Scan Page for angled notebooks, shadows, or front-and-back recipe cards (up to 5 pages)\n• Two-column cookbook pages are automatically read column-by-column\n• Everything runs offline on your phone — no API key or sign-in needed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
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
                    onSuccessAnimationComplete = viewModel::completeSavedAnimation,
                )
            }
        }
    }
}

@Composable
private fun FeedbackBanner(
    title: String,
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)?
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = contentColor
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRetry != null) {
                    FilledTonalButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = contentColor)
                }
            }
        }
    }
}
