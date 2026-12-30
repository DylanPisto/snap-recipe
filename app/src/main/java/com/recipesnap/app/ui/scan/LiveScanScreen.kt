package com.recipesnap.app.ui.scan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.scanner.DetectedRecipeBlock
import com.recipesnap.app.data.scanner.LiveRecipeTextClassifier
import com.recipesnap.app.data.scanner.NormalizedRect
import com.recipesnap.app.data.scanner.RawOcrLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private val SCAN_RED = Color(0xFFE53935)
private val SCAN_ORANGE = Color(0xFFFF8C3B)
private val SCAN_READY_GREEN = Color(0xFF34A853)
private val SCAN_READY_GREEN_DEEP = Color(0xFF1E8E3E)
private val SCAN_WAIT_AMBER = Color(0xFFF7C948)
private val ACTIVE_CORNER_HIGHLIGHT = Color(0xFFFF9E7D)

private const val STEADY_HOLD_DURATION_MS = 1200L
private const val SCAN_SWEEP_DURATION_MS = 1800L
private const val MOTION_COOLDOWN_MS = 350L
private const val MOTION_RESET_THRESHOLD_MPS2 = 1.8f

private enum class ScanDragTarget {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE
}

private data class ScanRegionSnapshot(
    val viewportRegion: NormalizedRect,
    val viewWidth: Int,
    val viewHeight: Int
)

private fun scanRingTransitionColor(progress: Float): Color {
    val p = progress.coerceIn(0f, 1f)
    return when {
        p < 0.25f -> lerp(Color.White.copy(alpha = 0.26f), SCAN_RED, p / 0.25f)
        p < 0.62f -> lerp(SCAN_RED, SCAN_ORANGE, (p - 0.25f) / 0.37f)
        else -> lerp(SCAN_ORANGE, SCAN_READY_GREEN, (p - 0.62f) / 0.38f)
    }
}

@Composable
fun LiveScanScreen(
    viewModel: LiveScanViewModel,
    onBack: () -> Unit,
    onOpenPhotoUpload: () -> Unit,
    onOpenSettings: () -> Unit,
    onRecipeFormatted: (RecipeDraft) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(uiState.formattedDraft) {
        val draft = uiState.formattedDraft
        if (draft != null) {
            viewModel.consumeFormattedDraft()
            onRecipeFormatted(draft)
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionFallback(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenPhotoUpload = onOpenPhotoUpload,
            onBack = onBack
        )
        return
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var scanWindow by remember { mutableStateOf(LiveRecipeTextClassifier.DEFAULT_SCAN_VIEWPORT_REGION) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var isAdjustingBox by remember { mutableStateOf(false) }

    val scanRegionRef = remember {
        AtomicReference(
            ScanRegionSnapshot(
                viewportRegion = LiveRecipeTextClassifier.DEFAULT_SCAN_VIEWPORT_REGION,
                viewWidth = 0,
                viewHeight = 0
            )
        )
    }
    val isActivelyScanningRef = remember { AtomicBoolean(false) }
    val lastMotionMillisRef = remember { AtomicLong(0L) }

    LaunchedEffect(scanWindow, previewSize) {
        scanRegionRef.set(
            ScanRegionSnapshot(
                viewportRegion = scanWindow,
                viewWidth = previewSize.width,
                viewHeight = previewSize.height
            )
        )
    }

    LaunchedEffect(uiState.phase, uiState.isFormatting) {
        isActivelyScanningRef.set(uiState.phase == LiveScanPhase.SCANNING && !uiState.isFormatting)
        if (uiState.phase == LiveScanPhase.READY) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            ScanSuccessChime.playDing(context)
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        boundCamera?.cameraControl?.enableTorch(torchEnabled)
    }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val linearAccel = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        if (sensorManager != null && linearAccel != null) {
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val x = event.values[0]
                    val y = event.values[1]
                    val z = event.values[2]
                    val magnitude = sqrt(x * x + y * y + z * z)
                    if (magnitude > MOTION_RESET_THRESHOLD_MPS2) {
                        lastMotionMillisRef.set(SystemClock.elapsedRealtime())
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            sensorManager.registerListener(listener, linearAccel, SensorManager.SENSOR_DELAY_UI)
            onDispose {
                sensorManager.unregisterListener(listener)
            }
        } else {
            onDispose {}
        }
    }

    LaunchedEffect(uiState.phase, uiState.isFormatting, isAdjustingBox) {
        if (uiState.isFormatting) return@LaunchedEffect
        when (uiState.phase) {
            LiveScanPhase.WAITING_TO_STEADY -> {
                if (isAdjustingBox) {
                    viewModel.resetSteadyDelay()
                    return@LaunchedEffect
                }
                var steadyElapsedMs = 0L
                val stepMs = 16L
                while (steadyElapsedMs < STEADY_HOLD_DURATION_MS) {
                    delay(stepMs)
                    val quietForMs = SystemClock.elapsedRealtime() - lastMotionMillisRef.get()
                    if (quietForMs < MOTION_COOLDOWN_MS) {
                        steadyElapsedMs = 0L
                        viewModel.resetSteadyDelay()
                    } else {
                        steadyElapsedMs += stepMs
                        viewModel.updateHoldProgress(
                            steadyElapsedMs.toFloat() / STEADY_HOLD_DURATION_MS.toFloat()
                        )
                    }
                }
            }

            LiveScanPhase.SCANNING -> {
                if (isAdjustingBox) {
                    viewModel.rescan()
                    return@LaunchedEffect
                }
                var scanElapsedMs = 0L
                val stepMs = 16L
                while (scanElapsedMs < SCAN_SWEEP_DURATION_MS) {
                    delay(stepMs)
                    scanElapsedMs += stepMs
                    viewModel.updateScanProgress(
                        scanElapsedMs.toFloat() / SCAN_SWEEP_DURATION_MS.toFloat()
                    )
                }
            }

            LiveScanPhase.READY -> Unit
        }
    }

    val animatedScanProgress by animateFloatAsState(
        targetValue = uiState.scanProgress,
        animationSpec = tween(durationMillis = 48, easing = LinearEasing),
        label = "scanSweepProgress"
    )

    val animatedHoldProgress by animateFloatAsState(
        targetValue = uiState.holdProgress,
        animationSpec = tween(durationMillis = 48, easing = LinearEasing),
        label = "holdSteadyProgress"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { previewSize = it }
    ) {
        LiveCameraPreviewWithOcr(
            scanRegionRef = scanRegionRef,
            isActivelyScanningRef = isActivelyScanningRef,
            onCameraBound = { boundCamera = it },
            onFrameRecognized = viewModel::onFrameRecognized,
            modifier = Modifier.fillMaxSize()
        )

        ScanWindowOverlay(
            scanWindow = scanWindow,
            previewSize = previewSize,
            phase = uiState.phase,
            holdProgress = animatedHoldProgress,
            scanProgress = animatedScanProgress,
            isAdjustingBox = isAdjustingBox,
            isFormatting = uiState.isFormatting,
            onAdjustingChange = { adjusting -> isAdjustingBox = adjusting },
            onScanWindowChange = { scanWindow = it },
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                    )
                )
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.52f)
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = !uiState.isFormatting
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.62f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dotColor = when {
                        uiState.isFormatting -> SCAN_WAIT_AMBER
                        uiState.phase == LiveScanPhase.SCANNING -> scanRingTransitionColor(animatedScanProgress)
                        uiState.phase == LiveScanPhase.READY -> SCAN_READY_GREEN
                        else -> SCAN_WAIT_AMBER
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(dotColor, CircleShape)
                    )
                    val headerLabel = when {
                        uiState.isFormatting -> "Sorting with Gemini Nano..."
                        isAdjustingBox -> "Adjusting scan box..."
                        uiState.phase == LiveScanPhase.WAITING_TO_STEADY -> "Hold steady on recipe..."
                        uiState.phase == LiveScanPhase.SCANNING -> "Scanning recipe..."
                        else -> "Recipe scanned"
                    }
                    Text(
                        text = headerLabel,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (torchEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Black.copy(alpha = 0.52f)
                }
            ) {
                IconButton(onClick = { torchEnabled = !torchEnabled }) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                        contentDescription = if (torchEnabled) "Turn off flash" else "Turn on flash",
                        tint = Color.White
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            uiState.errorMessage?.let { message ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = message,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        TextButton(onClick = viewModel::dismissError) {
                            Text(
                                text = "OK",
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            ScanStatusChip(
                phase = uiState.phase,
                statusHint = uiState.statusHint,
                detectedTitle = uiState.detectedTitle,
                capturedCount = uiState.capturedLines.size
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.hasCapturedContent) {
                    Surface(
                        onClick = viewModel::scanMore,
                        modifier = Modifier.size(52.dp),
                        enabled = !uiState.isFormatting && uiState.phase != LiveScanPhase.SCANNING,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.58f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Scan another section",
                                tint = Color.White
                            )
                        }
                    }
                }

                val canFormat = uiState.hasCapturedContent &&
                    uiState.phase == LiveScanPhase.READY &&
                    !uiState.isFormatting
                val canScanNow = uiState.phase == LiveScanPhase.WAITING_TO_STEADY &&
                    !uiState.isFormatting

                Button(
                    onClick = {
                        if (canFormat) {
                            viewModel.formatCapturedWithGemini()
                        } else if (canScanNow) {
                            viewModel.startScanningNow()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    enabled = canFormat || canScanNow,
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        disabledContainerColor = Color.White.copy(alpha = 0.18f),
                        disabledContentColor = Color.White.copy(alpha = 0.72f)
                    )
                ) {
                    when {
                        uiState.isFormatting -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Formatting...", fontWeight = FontWeight.Bold)
                        }

                        uiState.phase == LiveScanPhase.SCANNING -> {
                            Text(
                                text = "Scanning...",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        canFormat -> {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Format Recipe",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        else -> {
                            Text(
                                text = "Scan Now",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (uiState.hasCapturedContent || uiState.phase == LiveScanPhase.SCANNING) {
                    Surface(
                        onClick = viewModel::rescan,
                        modifier = Modifier.size(52.dp),
                        enabled = !uiState.isFormatting,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.58f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Rescan recipe",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TextButton(
                    onClick = onOpenPhotoUpload,
                    enabled = !uiState.isFormatting
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color.White.copy(alpha = 0.85f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Or upload a photo / doc instead",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanStatusChip(
    phase: LiveScanPhase,
    statusHint: String?,
    detectedTitle: String?,
    capturedCount: Int
) {
    if (phase == LiveScanPhase.READY) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = Color.Black.copy(alpha = 0.64f),
            border = BorderStroke(1.dp, SCAN_READY_GREEN.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = SCAN_READY_GREEN
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = detectedTitle ?: "Recipe captured",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$capturedCount lines sorted in background • Tap + to scan another page",
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else if (statusHint != null && phase == LiveScanPhase.WAITING_TO_STEADY) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color.Black.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
        ) {
            Text(
                text = statusHint,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                color = Color.White.copy(alpha = 0.92f),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun LiveCameraPreviewWithOcr(
    scanRegionRef: AtomicReference<ScanRegionSnapshot>,
    isActivelyScanningRef: AtomicBoolean,
    onCameraBound: (Camera) -> Unit,
    onFrameRecognized: (List<DetectedRecipeBlock>, Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val recognizer = remember {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val isProcessing = remember { AtomicBoolean(false) }

    DisposableEffect(lifecycleOwner, previewView) {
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

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imageAnalysis ->
                        imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (disposed ||
                                !isActivelyScanningRef.get() ||
                                mediaImage == null ||
                                !isProcessing.compareAndSet(false, true)
                            ) {
                                imageProxy.close()
                                return@setAnalyzer
                            }

                            val rotation = imageProxy.imageInfo.rotationDegrees
                            val uprightWidth = when (rotation) {
                                90, 270 -> imageProxy.height
                                else -> imageProxy.width
                            }
                            val uprightHeight = when (rotation) {
                                90, 270 -> imageProxy.width
                                else -> imageProxy.height
                            }

                            val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
                            recognizer.process(inputImage)
                                .addOnSuccessListener { visionText ->
                                    if (disposed || !isActivelyScanningRef.get()) return@addOnSuccessListener
                                    val rawLines = visionText.textBlocks.flatMap { block ->
                                        block.lines.mapNotNull { line ->
                                            val box = line.boundingBox ?: return@mapNotNull null
                                            RawOcrLine(
                                                text = line.text,
                                                left = box.left,
                                                top = box.top,
                                                right = box.right,
                                                bottom = box.bottom
                                            )
                                        }
                                    }
                                    val snapshot = scanRegionRef.get()
                                    val imageScanRegion = if (snapshot.viewWidth > 0 && snapshot.viewHeight > 0) {
                                        LiveRecipeTextClassifier.mapViewportRegionToImageRegion(
                                            viewportRegion = snapshot.viewportRegion,
                                            uprightImageWidth = uprightWidth,
                                            uprightImageHeight = uprightHeight,
                                            viewWidth = snapshot.viewWidth.toFloat(),
                                            viewHeight = snapshot.viewHeight.toFloat()
                                        )
                                    } else {
                                        snapshot.viewportRegion
                                    }
                                    val classified = LiveRecipeTextClassifier.classifyFrame(
                                        rawLines = rawLines,
                                        imageWidth = uprightWidth,
                                        imageHeight = uprightHeight,
                                        scanRegion = imageScanRegion
                                    )
                                    onFrameRecognized(classified, uprightWidth, uprightHeight)
                                }
                                .addOnCompleteListener {
                                    isProcessing.set(false)
                                    imageProxy.close()
                                }
                        }
                    }

                runCatching {
                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                    onCameraBound(camera)
                }
            },
            mainExecutor
        )

        onDispose {
            disposed = true
            runCatching { boundProvider?.unbindAll() }
            runCatching {
                analysisExecutor.execute {
                    runCatching { recognizer.close() }
                }
            }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

@Composable
private fun ScanWindowOverlay(
    scanWindow: NormalizedRect,
    previewSize: IntSize,
    phase: LiveScanPhase,
    holdProgress: Float,
    scanProgress: Float,
    isAdjustingBox: Boolean,
    isFormatting: Boolean,
    onAdjustingChange: (Boolean) -> Unit,
    onScanWindowChange: (NormalizedRect) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val latestWindow by rememberUpdatedState(scanWindow)
    val latestPreviewSize by rememberUpdatedState(previewSize)
    val latestOnChange by rememberUpdatedState(onScanWindowChange)
    val latestOnAdjusting by rememberUpdatedState(onAdjustingChange)

    var activeDragTarget by remember { mutableStateOf<ScanDragTarget?>(null) }
    val cornerTouchSlopPx = with(density) { 34.dp.toPx() }

    val morphFill = remember { Animatable(0f) }
    val pulseScale = remember { Animatable(1f) }
    val rippleProgress = remember { Animatable(0f) }
    val tickProgress = remember { Animatable(0f) }

    LaunchedEffect(phase) {
        if (phase == LiveScanPhase.READY) {
            morphFill.snapTo(0f)
            pulseScale.snapTo(1f)
            rippleProgress.snapTo(0f)
            tickProgress.snapTo(0f)

            launch {
                morphFill.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                )
            }
            launch {
                pulseScale.animateTo(
                    targetValue = 1.13f,
                    animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)
                )
                pulseScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = 400f)
                )
            }
            launch {
                rippleProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
                )
            }

            delay(85L)
            tickProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
            )
        } else {
            morphFill.snapTo(0f)
            pulseScale.snapTo(1f)
            rippleProgress.snapTo(0f)
            tickProgress.snapTo(0f)
        }
    }

    Box(
        modifier = modifier.pointerInput(isFormatting) {
            if (isFormatting) return@pointerInput
            detectDragGestures(
                onDragStart = { startOffset ->
                    val w = latestPreviewSize.width.toFloat()
                    val h = latestPreviewSize.height.toFloat()
                    if (w <= 0f || h <= 0f) return@detectDragGestures

                    val box = latestWindow
                    val leftPx = box.left * w
                    val topPx = box.top * h
                    val rightPx = box.right * w
                    val bottomPx = box.bottom * h

                    val target = when {
                        hypot(startOffset.x - leftPx, startOffset.y - topPx) <= cornerTouchSlopPx ->
                            ScanDragTarget.TOP_LEFT
                        hypot(startOffset.x - rightPx, startOffset.y - topPx) <= cornerTouchSlopPx ->
                            ScanDragTarget.TOP_RIGHT
                        hypot(startOffset.x - leftPx, startOffset.y - bottomPx) <= cornerTouchSlopPx ->
                            ScanDragTarget.BOTTOM_LEFT
                        hypot(startOffset.x - rightPx, startOffset.y - bottomPx) <= cornerTouchSlopPx ->
                            ScanDragTarget.BOTTOM_RIGHT
                        startOffset.x in leftPx..rightPx && startOffset.y in topPx..bottomPx ->
                            ScanDragTarget.MOVE
                        else -> null
                    }
                    if (target != null) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnAdjusting(true)
                    }
                    activeDragTarget = target
                },
                onDragEnd = {
                    activeDragTarget = null
                    latestOnAdjusting(false)
                },
                onDragCancel = {
                    activeDragTarget = null
                    latestOnAdjusting(false)
                },
                onDrag = { change, dragAmount ->
                    val target = activeDragTarget ?: return@detectDragGestures
                    val w = latestPreviewSize.width.toFloat()
                    val h = latestPreviewSize.height.toFloat()
                    if (w <= 0f || h <= 0f) return@detectDragGestures

                    change.consume()
                    val dx = dragAmount.x / w
                    val dy = dragAmount.y / h
                    val cur = latestWindow

                    val updated = when (target) {
                        ScanDragTarget.TOP_LEFT -> cur.copy(
                            left = (cur.left + dx).coerceIn(0.03f, cur.right - 0.34f),
                            top = (cur.top + dy).coerceIn(0.12f, cur.bottom - 0.16f)
                        )

                        ScanDragTarget.TOP_RIGHT -> cur.copy(
                            top = (cur.top + dy).coerceIn(0.12f, cur.bottom - 0.16f),
                            right = (cur.right + dx).coerceIn(cur.left + 0.34f, 0.97f)
                        )

                        ScanDragTarget.BOTTOM_LEFT -> cur.copy(
                            left = (cur.left + dx).coerceIn(0.03f, cur.right - 0.34f),
                            bottom = (cur.bottom + dy).coerceIn(cur.top + 0.16f, 0.67f)
                        )

                        ScanDragTarget.BOTTOM_RIGHT -> cur.copy(
                            right = (cur.right + dx).coerceIn(cur.left + 0.34f, 0.97f),
                            bottom = (cur.bottom + dy).coerceIn(cur.top + 0.16f, 0.67f)
                        )

                        ScanDragTarget.MOVE -> {
                            val width = cur.width
                            val height = cur.height
                            val newLeft = (cur.left + dx).coerceIn(0.03f, 0.97f - width)
                            val newTop = (cur.top + dy).coerceIn(0.12f, 0.67f - height)
                            NormalizedRect(newLeft, newTop, newLeft + width, newTop + height)
                        }
                    }
                    latestOnChange(updated)
                }
            )
        }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = scanWindow.left * size.width
            val top = scanWindow.top * size.height
            val right = scanWindow.right * size.width
            val bottom = scanWindow.bottom * size.height
            val boxW = (right - left).coerceAtLeast(1f)
            val boxH = (bottom - top).coerceAtLeast(1f)
            val radiusPx = 22.dp.toPx()

            val boxRoundRect = RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )

            val scrimPath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRoundRect(boxRoundRect)
            }
            drawPath(path = scrimPath, color = Color.Black.copy(alpha = 0.56f))

            val boxClipPath = Path().apply {
                addRoundRect(boxRoundRect)
            }
            val center = Offset((left + right) * 0.5f, (top + bottom) * 0.5f)
            val baseRingRadius = minOf(45.dp.toPx(), minOf(boxW, boxH) * 0.25f)
            val liveScanColor = scanRingTransitionColor(scanProgress)

            if (phase == LiveScanPhase.SCANNING && !isFormatting && !isAdjustingBox) {
                clipPath(boxClipPath) {
                    val sweepY = top + boxH * scanProgress.coerceIn(0f, 1f)
                    val bandHeight = 48.dp.toPx()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                liveScanColor.copy(alpha = liveScanColor.alpha * 0.16f),
                                liveScanColor.copy(alpha = liveScanColor.alpha * 0.3f)
                            ),
                            startY = sweepY - bandHeight,
                            endY = sweepY
                        ),
                        topLeft = Offset(left, sweepY - bandHeight),
                        size = Size(boxW, bandHeight)
                    )
                }
            }

            val showCenterRing = !isFormatting && !isAdjustingBox && (
                phase == LiveScanPhase.READY ||
                    phase == LiveScanPhase.SCANNING ||
                    (phase == LiveScanPhase.WAITING_TO_STEADY && holdProgress > 0.05f)
                )

            if (showCenterRing) {
                clipPath(boxClipPath) {
                    val morph = morphFill.value.coerceIn(0f, 1f)
                    val scale = if (phase == LiveScanPhase.READY) pulseScale.value else 1f
                    val ripple = rippleProgress.value.coerceIn(0f, 1f)
                    val tick = tickProgress.value.coerceIn(0f, 1f)

                    val boxDimAlpha = when (phase) {
                        LiveScanPhase.WAITING_TO_STEADY -> (holdProgress * 0.14f).coerceIn(0f, 0.14f)
                        LiveScanPhase.SCANNING -> 0.22f
                        LiveScanPhase.READY -> 0.22f + 0.12f * morph
                    }
                    drawRect(
                        color = Color.Black.copy(alpha = boxDimAlpha),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH)
                    )

                    if (phase == LiveScanPhase.READY && ripple > 0f && ripple < 1f) {
                        drawCircle(
                            color = SCAN_READY_GREEN.copy(alpha = (1f - ripple) * 0.58f),
                            radius = baseRingRadius * (1f + 1.38f * ripple),
                            center = center,
                            style = Stroke(
                                width = (3.5.dp.toPx() * (1f - 0.55f * ripple)).coerceAtLeast(1f)
                            )
                        )
                        val ripple2 = ((ripple - 0.16f) / 0.84f).coerceIn(0f, 1f)
                        if (ripple2 > 0f) {
                            drawCircle(
                                color = Color(0xFF81C995).copy(alpha = (1f - ripple2) * 0.45f),
                                radius = baseRingRadius * (1f + 0.96f * ripple2),
                                center = center,
                                style = Stroke(
                                    width = (2.5.dp.toPx() * (1f - 0.5f * ripple2)).coerceAtLeast(1f)
                                )
                            )
                        }
                    }

                    val ringRadius = (baseRingRadius * scale).coerceAtLeast(1f)
                    val ringStroke = if (phase == LiveScanPhase.WAITING_TO_STEADY) {
                        4.5.dp.toPx()
                    } else {
                        6.dp.toPx()
                    }

                    val backingAlpha = when (phase) {
                        LiveScanPhase.WAITING_TO_STEADY -> (holdProgress * 0.36f).coerceIn(0f, 0.36f)
                        LiveScanPhase.SCANNING -> 0.44f
                        LiveScanPhase.READY -> 0.44f * (1f - morph)
                    }
                    if (backingAlpha > 0.01f) {
                        drawCircle(
                            color = Color(0xFF100E0D).copy(alpha = backingAlpha),
                            radius = ringRadius + ringStroke * 0.4f,
                            center = center
                        )
                    }

                    val trackAlpha = when (phase) {
                        LiveScanPhase.WAITING_TO_STEADY -> (holdProgress * 0.2f).coerceIn(0f, 0.2f)
                        LiveScanPhase.SCANNING -> 0.2f
                        LiveScanPhase.READY -> 0.2f * (1f - morph)
                    }
                    if (trackAlpha > 0.01f) {
                        drawCircle(
                            color = Color.White.copy(alpha = trackAlpha),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = ringStroke)
                        )
                    }

                    val sweepFraction = when (phase) {
                        LiveScanPhase.WAITING_TO_STEADY -> holdProgress.coerceIn(0f, 1f)
                        LiveScanPhase.SCANNING -> scanProgress.coerceIn(0f, 1f)
                        LiveScanPhase.READY -> 1f
                    }
                    val arcColor = when (phase) {
                        LiveScanPhase.WAITING_TO_STEADY -> Color.White.copy(
                            alpha = (0.18f + holdProgress * 0.22f).coerceIn(0.18f, 0.4f)
                        )
                        LiveScanPhase.SCANNING -> liveScanColor
                        LiveScanPhase.READY -> SCAN_READY_GREEN
                    }
                    if (sweepFraction > 0.005f) {
                        drawArc(
                            color = arcColor,
                            startAngle = -90f,
                            sweepAngle = 360f * sweepFraction,
                            useCenter = false,
                            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                            size = Size(ringRadius * 2f, ringRadius * 2f),
                            style = Stroke(width = ringStroke, cap = StrokeCap.Round)
                        )
                        if (phase == LiveScanPhase.SCANNING && sweepFraction < 0.99f) {
                            val angleRad = (sweepFraction * 360.0 - 90.0) * PI / 180.0
                            drawCircle(
                                color = Color.White.copy(
                                    alpha = (0.35f + 0.6f * scanProgress).coerceIn(0.35f, 0.95f)
                                ),
                                radius = ringStroke * 0.45f,
                                center = Offset(
                                    center.x + (ringRadius * cos(angleRad)).toFloat(),
                                    center.y + (ringRadius * sin(angleRad)).toFloat()
                                )
                            )
                        }
                    }

                    if (phase == LiveScanPhase.READY && morph > 0.01f) {
                        drawCircle(
                            color = SCAN_READY_GREEN.copy(alpha = morph * 0.26f),
                            radius = ringRadius * 1.18f,
                            center = center
                        )
                        val fillRadius = ((ringRadius + ringStroke * 0.5f) * (0.22f + 0.78f * morph))
                            .coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(SCAN_READY_GREEN, SCAN_READY_GREEN_DEEP),
                                center = Offset(
                                    center.x - fillRadius * 0.25f,
                                    center.y - fillRadius * 0.25f
                                ),
                                radius = fillRadius * 1.45f
                            ),
                            radius = fillRadius,
                            center = center,
                            alpha = morph
                        )
                    }

                    if (phase == LiveScanPhase.READY && tick > 0.01f) {
                        val fullTickPath = Path().apply {
                            moveTo(center.x - ringRadius * 0.36f, center.y + ringRadius * 0.02f)
                            lineTo(center.x - ringRadius * 0.08f, center.y + ringRadius * 0.3f)
                            lineTo(center.x + ringRadius * 0.4f, center.y - ringRadius * 0.24f)
                        }
                        val drawnTickPath = Path()
                        val pathMeasure = PathMeasure()
                        pathMeasure.setPath(fullTickPath, false)
                        pathMeasure.getSegment(0f, pathMeasure.length * tick, drawnTickPath, true)
                        drawPath(
                            path = drawnTickPath,
                            color = Color.White,
                            style = Stroke(
                                width = (ringRadius * 0.165f).coerceAtLeast(4.dp.toPx()),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }
            }

            val frameBorderColor = when {
                activeDragTarget != null -> ACTIVE_CORNER_HIGHLIGHT.copy(alpha = 0.78f)
                phase == LiveScanPhase.READY -> SCAN_READY_GREEN.copy(alpha = 0.78f)
                phase == LiveScanPhase.SCANNING -> liveScanColor.copy(
                    alpha = (0.36f + scanProgress * 0.44f).coerceIn(0.36f, 0.8f)
                )
                else -> Color.White.copy(alpha = 0.36f)
            }
            drawRoundRect(
                color = frameBorderColor,
                topLeft = Offset(left, top),
                size = Size(boxW, boxH),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = 1.6.dp.toPx())
            )

            val arm = minOf(24.dp.toPx(), minOf(boxW, boxH) * 0.32f)
            val bracketStroke = 3.5.dp.toPx()

            fun cornerColor(target: ScanDragTarget): Color = when {
                activeDragTarget == target || activeDragTarget == ScanDragTarget.MOVE ->
                    ACTIVE_CORNER_HIGHLIGHT
                phase == LiveScanPhase.READY -> SCAN_READY_GREEN
                else -> Color.White
            }

            val tlColor = cornerColor(ScanDragTarget.TOP_LEFT)
            drawLine(tlColor, Offset(left, top + arm), Offset(left, top), bracketStroke, StrokeCap.Round)
            drawLine(tlColor, Offset(left, top), Offset(left + arm, top), bracketStroke, StrokeCap.Round)

            val trColor = cornerColor(ScanDragTarget.TOP_RIGHT)
            drawLine(trColor, Offset(right - arm, top), Offset(right, top), bracketStroke, StrokeCap.Round)
            drawLine(trColor, Offset(right, top), Offset(right, top + arm), bracketStroke, StrokeCap.Round)

            val blColor = cornerColor(ScanDragTarget.BOTTOM_LEFT)
            drawLine(blColor, Offset(left, bottom - arm), Offset(left, bottom), bracketStroke, StrokeCap.Round)
            drawLine(blColor, Offset(left, bottom), Offset(left + arm, bottom), bracketStroke, StrokeCap.Round)

            val brColor = cornerColor(ScanDragTarget.BOTTOM_RIGHT)
            drawLine(brColor, Offset(right - arm, bottom), Offset(right, bottom), bracketStroke, StrokeCap.Round)
            drawLine(brColor, Offset(right, bottom), Offset(right, bottom - arm), bracketStroke, StrokeCap.Round)
        }

        if (previewSize.height > 0 && !isFormatting) {
            val hintY = (previewSize.height * scanWindow.bottom + with(density) { 8.dp.toPx() }).roundToInt()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, hintY) },
                contentAlignment = Alignment.TopCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.48f)
                ) {
                    Text(
                        text = "Only scans inside box • Drag corners to resize",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionFallback(
    onRequestPermission: () -> Unit,
    onOpenPhotoUpload: () -> Unit,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back"
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(52.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Allow Camera to Scan Recipes",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Snap recipe waits until you hold steady over your recipe, then sweeps inside the scan box and sorts ingredients and method in the background.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Enable Camera Scanner")
            }
            OutlinedButton(
                onClick = onOpenPhotoUpload,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Upload a Photo Instead")
            }
        }
    }
}
