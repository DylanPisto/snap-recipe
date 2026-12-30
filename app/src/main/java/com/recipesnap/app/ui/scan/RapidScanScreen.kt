package com.recipesnap.app.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.data.local.NormalizedCropRect
import com.recipesnap.app.data.scanner.BackgroundScanQueue
import com.recipesnap.app.data.scanner.BackgroundScanQueueState
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val RAPID_GPAY_GREEN = Color(0xFF34A853)
private val RAPID_GPAY_GREEN_DEEP = Color(0xFF1E8E3E)
private val RAPID_GPAY_GREEN_SOFT = Color(0xFF81C995)

/**
 * Single-screen rapid cookbook scanner:
 * Frame the recipe inside the square box -> tap shutter -> instant Google Pay emerald tick + ding ->
 * photo is cropped to the exact square and queued to [BackgroundScanQueue] while you flip pages.
 */
@Composable
fun RapidScanScreen(
    backgroundScanQueue: BackgroundScanQueue,
    handwritingPackInstalled: Boolean,
    onBack: () -> Unit,
    onOpenUnorganized: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val queueState by backgroundScanQueue.state.collectAsStateWithLifecycle()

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
    var preferHandwriting by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var sessionSnappedCount by remember { mutableIntStateOf(0) }
    var tickNonce by remember { mutableIntStateOf(0) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    val squareVerticalOffsetPx = with(density) { 18.dp.toPx() }
    val activeSquareCropRect = remember(previewSize, squareVerticalOffsetPx) {
        if (previewSize.width <= 0 || previewSize.height <= 0) {
            null
        } else {
            val w = previewSize.width.toFloat()
            val h = previewSize.height.toFloat()
            val (left, top, right, bottom) = computeSquareScanBounds(w, h, squareVerticalOffsetPx)
            NormalizedCropRect(
                left = left / w,
                top = top / h,
                right = right / w,
                bottom = bottom / h,
                viewportAspectRatio = w / h,
            )
        }
    }

    val captureExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            captureExecutor.shutdown()
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        boundCamera?.cameraControl?.enableTorch(torchEnabled)
    }

    LaunchedEffect(captureError) {
        if (captureError != null) {
            delay(2_800L)
            captureError = null
        }
    }

    if (!hasCameraPermission) {
        RapidCameraPermissionFallback(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onBack = onBack,
        )
        return
    }

    val triggerCapture: () -> Unit = {
        val capture = imageCapture
        if (capture != null && !isCapturing) {
            isCapturing = true
            captureError = null
            val cropSnapshot = activeSquareCropRect
            val rapidDir = File(context.cacheDir, "rapid_scans").apply { mkdirs() }
            val photoFile = File(rapidDir, "shot_${UUID.randomUUID()}.jpg")
            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
            val mainExecutor = ContextCompat.getMainExecutor(context)

            capture.takePicture(
                outputOptions,
                captureExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        mainExecutor.execute {
                            isCapturing = false
                            sessionSnappedCount += 1
                            tickNonce += 1
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            backgroundScanQueue.enqueueCapturedFile(
                                file = photoFile,
                                preferHandwriting = preferHandwriting,
                                cropRect = cropSnapshot,
                            )
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        runCatching { photoFile.delete() }
                        mainExecutor.execute {
                            isCapturing = false
                            captureError = "Couldn't capture photo. Try again."
                        }
                    }
                },
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { previewSize = it },
    ) {
        RapidCameraPreview(
            onCameraReady = { camera, capture ->
                boundCamera = camera
                imageCapture = capture
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle shutter flash right when a snap lands
        RapidShutterFlash(
            triggerNonce = tickNonce,
            modifier = Modifier.fillMaxSize(),
        )

        // Square recipe scan box with darkened outer mask
        RecipePageReticleOverlay(
            justSnapped = tickNonce > 0,
            triggerNonce = tickNonce,
            verticalOffsetPx = squareVerticalOffsetPx,
            modifier = Modifier.fillMaxSize(),
        )

        // Top scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                    )
                ),
        )

        // Bottom scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                ),
        )

        // Top bar: Back, Live Background Queue Status Pill, Torch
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

            RapidQueueStatusPill(
                queueState = queueState,
                sessionSnappedCount = sessionSnappedCount,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 8.dp),
            )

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

        // Non-blocking Google Pay emerald checkmark + double ripple + ding over camera center
        RapidGooglePayTickBurst(
            triggerNonce = tickNonce,
            modifier = Modifier.align(Alignment.Center),
        )

        // Bottom controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(
                visible = captureError != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xCC9B2226),
                ) {
                    Text(
                        text = captureError.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }

            if (handwritingPackInstalled) {
                Surface(
                    onClick = { preferHandwriting = !preferHandwriting },
                    shape = RoundedCornerShape(20.dp),
                    color = if (preferHandwriting) {
                        RAPID_GPAY_GREEN.copy(alpha = 0.9f)
                    } else {
                        Color.Black.copy(alpha = 0.56f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (preferHandwriting) Color.White.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.22f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Draw,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = Color.White,
                        )
                        Text(
                            text = if (preferHandwriting) "Handwriting mode ON" else "Handwriting mode",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            } else {
                Text(
                    text = if (sessionSnappedCount == 0) {
                        "Fit recipe inside the square • flip pages freely"
                    } else {
                        "Ready for the next recipe"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.88f),
                    textAlign = TextAlign.Center,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left slot: jump straight to Unorganized once anything is queued/saved
                Box(
                    modifier = Modifier.width(104.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (sessionSnappedCount > 0 || queueState.isWorking) {
                        Surface(
                            onClick = onOpenUnorganized,
                            shape = RoundedCornerShape(22.dp),
                            color = Color.Black.copy(alpha = 0.62f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Inbox,
                                    contentDescription = "Open Unorganized",
                                    modifier = Modifier.size(16.dp),
                                    tint = RAPID_GPAY_GREEN_SOFT,
                                )
                                Text(
                                    text = "Inbox",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Center shutter button
                RapidShutterButton(
                    isCapturing = isCapturing,
                    enabled = imageCapture != null && !isCapturing,
                    onClick = triggerCapture,
                )

                // Right slot: Done pill
                Box(
                    modifier = Modifier.width(104.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Surface(
                        onClick = onBack,
                        shape = RoundedCornerShape(22.dp),
                        color = if (sessionSnappedCount > 0) {
                            RAPID_GPAY_GREEN
                        } else {
                            Color.Black.copy(alpha = 0.62f)
                        },
                        border = if (sessionSnappedCount > 0) {
                            null
                        } else {
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                        },
                    ) {
                        Text(
                            text = if (sessionSnappedCount > 0) "Done ($sessionSnappedCount)" else "Done",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RapidQueueStatusPill(
    queueState: BackgroundScanQueueState,
    sessionSnappedCount: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.widthIn(max = 248.dp),
        shape = RoundedCornerShape(22.dp),
        color = Color.Black.copy(alpha = 0.66f),
        border = BorderStroke(
            1.dp,
            if (queueState.isWorking) RAPID_GPAY_GREEN.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.16f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (queueState.isWorking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = RAPID_GPAY_GREEN_SOFT,
                    )
                } else if (sessionSnappedCount > 0) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = RAPID_GPAY_GREEN_SOFT,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = Color.White,
                    )
                }

                val label = when {
                    queueState.isWorking -> {
                        val done = queueState.completedCount
                        val total = queueState.totalInBatch.coerceAtLeast(queueState.activeCount)
                        if (done > 0) {
                            "Saving $done/$total • ${queueState.activeCount} left"
                        } else {
                            "Processing ${queueState.activeCount} in background"
                        }
                    }
                    sessionSnappedCount > 0 -> {
                        val noun = if (sessionSnappedCount == 1) "page" else "pages"
                        "$sessionSnappedCount $noun queued"
                    }
                    else -> "Rapid Recipe Scan"
                }

                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (queueState.isWorking) {
                Spacer(modifier = Modifier.height(5.dp))
                val progress = queueState.progressFraction
                if (progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = RAPID_GPAY_GREEN_SOFT,
                        trackColor = Color.White.copy(alpha = 0.2f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = RAPID_GPAY_GREEN_SOFT,
                        trackColor = Color.White.copy(alpha = 0.2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RapidShutterButton(
    isCapturing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val innerScale by animateFloatAsState(
        targetValue = if (isCapturing) 0.84f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "shutterScale",
    )

    Box(
        modifier = Modifier
            .size(78.dp)
            .clip(CircleShape)
            .border(4.dp, Color.White, CircleShape)
            .padding(6.dp)
            .scale(innerScale)
            .clip(CircleShape)
            .background(if (enabled) Color.White else Color.White.copy(alpha = 0.55f))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isCapturing) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 3.dp,
                color = RAPID_GPAY_GREEN,
            )
        }
    }
}

/**
 * Non-blocking Google Pay-style emerald checkmark + double ripple + ding burst
 * rendered briefly over the live camera preview after each captured page.
 */
@Composable
private fun RapidGooglePayTickBurst(
    triggerNonce: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fillProgress = remember { Animatable(0f) }
    val pulseScale = remember { Animatable(0.6f) }
    val rippleProgress = remember { Animatable(0f) }
    val tickProgress = remember { Animatable(0f) }
    val overallAlpha = remember { Animatable(0f) }

    LaunchedEffect(triggerNonce) {
        if (triggerNonce <= 0) return@LaunchedEffect

        launch { ScanSuccessChime.playDing(context) }

        overallAlpha.snapTo(1f)
        fillProgress.snapTo(0f)
        pulseScale.snapTo(0.72f)
        rippleProgress.snapTo(0f)
        tickProgress.snapTo(0f)

        launch {
            fillProgress.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
        }
        launch {
            pulseScale.animateTo(1.14f, tween(110, easing = FastOutSlowInEasing))
            pulseScale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 460f))
        }
        launch {
            rippleProgress.animateTo(1f, tween(580, easing = FastOutSlowInEasing))
        }

        delay(55L)
        tickProgress.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        delay(280L)
        overallAlpha.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
    }

    if (overallAlpha.value <= 0.01f) return

    Box(
        modifier = modifier.size(164.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val alpha = overallAlpha.value.coerceIn(0f, 1f)
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val baseRadius = 38.dp.toPx()
            val ringRadius = (baseRadius * pulseScale.value).coerceAtLeast(1f)
            val ripple = rippleProgress.value.coerceIn(0f, 1f)
            val fill = fillProgress.value.coerceIn(0f, 1f)
            val tick = tickProgress.value.coerceIn(0f, 1f)

            if (ripple > 0f && ripple < 1f) {
                drawCircle(
                    color = RAPID_GPAY_GREEN.copy(alpha = (1f - ripple) * 0.62f * alpha),
                    radius = baseRadius * (1f + 1.3f * ripple),
                    center = center,
                    style = Stroke(width = (3.5.dp.toPx() * (1f - 0.5f * ripple)).coerceAtLeast(1f)),
                )
                val r2 = ((ripple - 0.16f) / 0.84f).coerceIn(0f, 1f)
                if (r2 > 0f) {
                    drawCircle(
                        color = RAPID_GPAY_GREEN_SOFT.copy(alpha = (1f - r2) * 0.48f * alpha),
                        radius = baseRadius * (1f + 0.9f * r2),
                        center = center,
                        style = Stroke(width = (2.5.dp.toPx() * (1f - 0.45f * r2)).coerceAtLeast(1f)),
                    )
                }
            }

            // Soft emerald halo
            drawCircle(
                color = RAPID_GPAY_GREEN.copy(alpha = 0.26f * fill * alpha),
                radius = ringRadius * 1.18f,
                center = center,
            )

            // Radial emerald circle
            val fillRadius = (ringRadius * (0.35f + 0.65f * fill)).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(RAPID_GPAY_GREEN, RAPID_GPAY_GREEN_DEEP),
                    center = Offset(center.x - fillRadius * 0.25f, center.y - fillRadius * 0.25f),
                    radius = fillRadius * 1.45f,
                ),
                radius = fillRadius,
                center = center,
                alpha = fill * alpha,
            )

            // Crisp animated white checkmark
            if (tick > 0.01f) {
                val fullTickPath = Path().apply {
                    moveTo(center.x - ringRadius * 0.36f, center.y + ringRadius * 0.02f)
                    lineTo(center.x - ringRadius * 0.08f, center.y + ringRadius * 0.30f)
                    lineTo(center.x + ringRadius * 0.40f, center.y - ringRadius * 0.24f)
                }
                val drawnTickPath = Path()
                val pm = PathMeasure()
                pm.setPath(fullTickPath, false)
                pm.getSegment(0f, pm.length * tick, drawnTickPath, true)
                drawPath(
                    path = drawnTickPath,
                    color = Color.White.copy(alpha = alpha),
                    style = Stroke(
                        width = (ringRadius * 0.17f).coerceAtLeast(4.dp.toPx()),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

@Composable
private fun RapidShutterFlash(
    triggerNonce: Int,
    modifier: Modifier = Modifier,
) {
    val flashAlpha = remember { Animatable(0f) }

    LaunchedEffect(triggerNonce) {
        if (triggerNonce <= 0) return@LaunchedEffect
        flashAlpha.snapTo(0.24f)
        flashAlpha.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
    }

    if (flashAlpha.value > 0.005f) {
        Box(
            modifier = modifier.background(Color.White.copy(alpha = flashAlpha.value)),
        )
    }
}

private data class SquareScanBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

private fun computeSquareScanBounds(
    viewportWidth: Float,
    viewportHeight: Float,
    verticalOffsetPx: Float,
): SquareScanBounds {
    val squareSize = minOf(viewportWidth * 0.86f, viewportHeight * 0.56f)
    val left = (viewportWidth - squareSize) * 0.5f
    val top = ((viewportHeight - squareSize) * 0.5f - verticalOffsetPx)
        .coerceIn(0f, (viewportHeight - squareSize).coerceAtLeast(0f))
    return SquareScanBounds(
        left = left,
        top = top,
        right = left + squareSize,
        bottom = top + squareSize,
    )
}

@Composable
private fun RecipePageReticleOverlay(
    justSnapped: Boolean,
    triggerNonce: Int,
    verticalOffsetPx: Float,
    modifier: Modifier = Modifier,
) {
    var highlightGreen by remember { mutableStateOf(false) }

    LaunchedEffect(triggerNonce) {
        if (triggerNonce > 0 && justSnapped) {
            highlightGreen = true
            delay(420L)
            highlightGreen = false
        }
    }

    val frameColor = if (highlightGreen) {
        RAPID_GPAY_GREEN_SOFT
    } else {
        Color.White.copy(alpha = 0.92f)
    }

    Canvas(modifier = modifier) {
        val (left, top, right, bottom) = computeSquareScanBounds(
            viewportWidth = size.width,
            viewportHeight = size.height,
            verticalOffsetPx = verticalOffsetPx,
        )
        val squareSize = right - left
        val maskColor = Color.Black.copy(alpha = 0.54f)

        // Darken the camera feed outside the square so only the scanned area stands out clearly.
        drawRect(
            color = maskColor,
            topLeft = Offset.Zero,
            size = Size(size.width, top.coerceAtLeast(0f)),
        )
        drawRect(
            color = maskColor,
            topLeft = Offset(0f, bottom),
            size = Size(size.width, (size.height - bottom).coerceAtLeast(0f)),
        )
        drawRect(
            color = maskColor,
            topLeft = Offset(0f, top),
            size = Size(left.coerceAtLeast(0f), squareSize),
        )
        drawRect(
            color = maskColor,
            topLeft = Offset(right, top),
            size = Size((size.width - right).coerceAtLeast(0f), squareSize),
        )

        // Subtle inner square outline
        drawRect(
            color = frameColor.copy(alpha = 0.32f),
            topLeft = Offset(left, top),
            size = Size(squareSize, squareSize),
            style = Stroke(width = 1.dp.toPx()),
        )

        // Crisp corner brackets
        val corner = 26.dp.toPx()
        val stroke = 3.5.dp.toPx()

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
private fun RapidCameraPreview(
    onCameraReady: (Camera, ImageCapture) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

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

                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                runCatching {
                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        capture,
                    )
                    previewView.setOnTouchListener { view, event ->
                        if (event.action == MotionEvent.ACTION_UP) {
                            val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                            val action = FocusMeteringAction.Builder(point).build()
                            camera.cameraControl.startFocusAndMetering(action)
                            view.performClick()
                        }
                        true
                    }
                    onCameraReady(camera, capture)
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed = true
            previewView.setOnTouchListener(null)
            runCatching { boundProvider?.unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

@Composable
private fun RapidCameraPermissionFallback(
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
                text = "Allow camera access so SnapRecipe can rapidly scan cookbook pages in the background.",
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
