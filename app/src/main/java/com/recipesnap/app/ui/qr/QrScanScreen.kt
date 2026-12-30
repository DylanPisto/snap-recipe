package com.recipesnap.app.ui.qr

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.qr.QrDecodeResult
import com.recipesnap.app.data.qr.RecipeDockQrCodec
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScanScreen(
    repository: RecipeRepository,
    exploreGroupStore: ExploreGroupStore,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existingRecipes by repository.observeRecipes().collectAsStateWithLifecycle(initialValue = emptyList())
    val groupPrefs by exploreGroupStore.state.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var detectedDock by remember { mutableStateOf<QrDecodeResult.Success?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var totalImportedCount by remember { mutableIntStateOf(0) }
    var isSaving by remember { mutableStateOf(false) }
    var lastRawPayload by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(torchEnabled, boundCamera) {
        boundCamera?.cameraControl?.enableTorch(torchEnabled)
    }

    if (!hasCameraPermission) {
        QrCameraPermissionFallback(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onBack = onBack,
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        LiveQrCameraPreview(
            isPaused = detectedDock != null || isSaving,
            onCameraBound = { boundCamera = it },
            onQrCodeDetected = { rawValue ->
                if (rawValue == lastRawPayload) return@LiveQrCameraPreview
                lastRawPayload = rawValue
                when (val decoded = RecipeDockQrCodec.decode(rawValue)) {
                    is QrDecodeResult.Success -> {
                        errorBanner = null
                        detectedDock = decoded
                    }
                    is QrDecodeResult.Invalid -> {
                        errorBanner = decoded.message
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        QrReticleOverlay(
            isDetected = detectedDock != null,
            modifier = Modifier.fillMaxSize(),
        )

        // Top scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent)
                    )
                ),
        )

        // Bottom scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                ),
        )

        // Top bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.52f),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.62f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color.White,
                    )
                    val label = if (totalImportedCount > 0) {
                        val noun = if (totalImportedCount == 1) "recipe" else "recipes"
                        "Added $totalImportedCount $noun"
                    } else {
                        "Scan Recipe Dock QR"
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (torchEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Black.copy(alpha = 0.52f)
                },
            ) {
                IconButton(onClick = { torchEnabled = !torchEnabled }) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                        contentDescription = if (torchEnabled) "Turn off flash" else "Turn on flash",
                        tint = Color.White,
                    )
                }
            }
        }

        // Bottom overlay
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            errorBanner?.let { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(
                            onClick = {
                                errorBanner = null
                                lastRawPayload = null
                            },
                        ) {
                            Text(
                                text = "Retry",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            val activeDock = detectedDock
            if (activeDock != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 12.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF2E5B3A),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeDock.dockName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val count = activeDock.drafts.size
                                val noun = if (count == 1) "recipe" else "recipes"
                                val pageInfo = if (activeDock.totalPages > 1) {
                                    " • Code ${activeDock.pageIndex}/${activeDock.totalPages}"
                                } else {
                                    ""
                                }
                                Text(
                                    text = "$count $noun ready to save locally$pageInfo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            activeDock.drafts.take(4).forEach { draft ->
                                val categorySuffix = if (draft.category.isBlank()) {
                                    ""
                                } else {
                                    " (${draft.category})"
                                }
                                Text(
                                    text = "• ${draft.title}$categorySuffix",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (activeDock.drafts.size > 4) {
                                Text(
                                    text = "+ ${activeDock.drafts.size - 4} more",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    detectedDock = null
                                    lastRawPayload = null
                                },
                                modifier = Modifier.weight(1f),
                                enabled = !isSaving,
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = {
                                    if (isSaving) return@Button
                                    isSaving = true
                                    scope.launch {
                                        val existingKeys = existingRecipes
                                            .map { it.title.trim().lowercase(Locale.ROOT) }
                                            .toMutableSet()
                                        val knownGroups = (
                                            groupPrefs.customGroups +
                                                existingRecipes.map { it.category.trim() }.filter { it.isNotEmpty() }
                                            )
                                            .distinctBy { it.lowercase(Locale.ROOT) }
                                            .toMutableList()

                                        var importedHere = 0
                                        for (draft in activeDock.drafts) {
                                            val key = draft.title.trim().lowercase(Locale.ROOT)
                                            if (key.isEmpty() || key in existingKeys) continue
                                            repository.saveRecipe(draft.toRecipe())
                                            existingKeys.add(key)
                                            importedHere++

                                            val cat = draft.category.trim()
                                            if (cat.isNotEmpty() && knownGroups.none { it.equals(cat, ignoreCase = true) }) {
                                                exploreGroupStore.addGroup(cat, knownGroups)
                                                knownGroups.add(cat)
                                            }
                                        }
                                        totalImportedCount += importedHere
                                        isSaving = false
                                        detectedDock = null
                                        if (activeDock.pageIndex >= activeDock.totalPages) {
                                            onBack()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1.4f),
                                enabled = !isSaving,
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (activeDock.pageIndex < activeDock.totalPages) {
                                        "Save & Scan Next"
                                    } else {
                                        "Save to Phone"
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                ) {
                    Text(
                        text = "Point at a friend's Recipe Dock QR code to copy their recipes straight onto your phone — no cloud or account needed.",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun LiveQrCameraPreview(
    isPaused: Boolean,
    onCameraBound: (Camera) -> Unit,
    onQrCodeDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }
    val isProcessing = remember { AtomicBoolean(false) }
    val pausedState = remember { AtomicBoolean(false) }
    pausedState.set(isPaused)

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var boundProvider: ProcessCameraProvider? = null
        var disposed = false

        cameraProviderFuture.addListener(
            {
                if (disposed) return@addListener
                val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull()
                    ?: return@addListener
                boundProvider = cameraProvider

                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }
                val resolutionSelector = androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        androidx.camera.core.resolutionselector.ResolutionStrategy(
                            android.util.Size(1280, 720),
                            androidx.camera.core.resolutionselector.ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(executor) { imageProxy ->
                    if (disposed || pausedState.get()) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    val mediaImage = imageProxy.image
                    if (mediaImage == null || !isProcessing.compareAndSet(false, true)) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    val inputImage = InputImage.fromMediaImage(
                        mediaImage,
                        imageProxy.imageInfo.rotationDegrees,
                    )
                    scanner.process(inputImage)
                        .addOnSuccessListener { barcodes ->
                            if (disposed) return@addOnSuccessListener
                            val match = barcodes.firstNotNullOfOrNull { barcode ->
                                barcode.rawValue?.takeIf { it.isNotBlank() }
                            }
                            if (match != null) {
                                mainExecutor.execute { onQrCodeDetected(match) }
                            }
                        }
                        .addOnCompleteListener {
                            isProcessing.set(false)
                            imageProxy.close()
                        }
                }

                runCatching {
                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    onCameraBound(camera)
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed = true
            runCatching { boundProvider?.unbindAll() }
            runCatching {
                executor.execute {
                    runCatching { scanner.close() }
                }
            }
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

@Composable
private fun QrReticleOverlay(
    isDetected: Boolean,
    modifier: Modifier = Modifier,
) {
    val frameColor = if (isDetected) {
        Color(0xFF78D189)
    } else {
        Color.White.copy(alpha = 0.88f)
    }

    Canvas(modifier = modifier) {
        val boxSize = size.minDimension * 0.64f
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2f - 28.dp.toPx()
        val right = left + boxSize
        val bottom = top + boxSize
        val corner = 28.dp.toPx()
        val stroke = 4.dp.toPx()

        drawLine(frameColor, Offset(left, top + corner), Offset(left, top), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)

        drawLine(frameColor, Offset(right - corner, top), Offset(right, top), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)

        drawLine(frameColor, Offset(left, bottom - corner), Offset(left, bottom), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)

        drawLine(frameColor, Offset(right - corner, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(right, bottom), Offset(right, bottom - corner), stroke, StrokeCap.Round)
    }
}

@Composable
private fun QrCameraPermissionFallback(
    onRequestPermission: () -> Unit,
    onBack: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Camera Access Needed",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Allow camera access so RecipeSnap can scan another phone's Recipe Dock QR code.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Allow Camera")
            }
            TextButton(onClick = onBack) {
                Text("Back")
            }
        }
    }
}
