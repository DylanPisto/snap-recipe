package com.recipesnap.app.ui.scan

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val GPAY_TERRACOTTA = Color(0xFFE65A2E)
private val GPAY_AMBER = Color(0xFFF7B733)
private val GPAY_GREEN = Color(0xFF34A853)
private val GPAY_GREEN_DEEP = Color(0xFF1E8E3E)
private val GPAY_GREEN_SOFT = Color(0xFF81C995)

/**
 * Full-screen Google Pay-inspired load, morph-to-checkmark, ripple, and ding overlay
 * displayed directly over the captured recipe photo while scanning and saving to Unorganized.
 */
@Composable
fun ScanAnimationOverlay(
    isSuccess: Boolean,
    previewImagePath: String?,
    titleText: String,
    subtitleText: String,
    onSuccessAnimationComplete: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val infinite = rememberInfiniteTransition(label = "gpayScanLoop")
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ringSpin",
    )
    val sweepBreath by infinite.animateFloat(
        initialValue = 72f,
        targetValue = 250f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ringSweep",
    )
    val colorCycle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ringColorCycle",
    )
    val beamProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanBeam",
    )

    val morphFill = remember { Animatable(0f) }
    val pulseScale = remember { Animatable(1f) }
    val rippleProgress = remember { Animatable(0f) }
    val tickProgress = remember { Animatable(0f) }

    LaunchedEffect(isSuccess) {
        if (isSuccess) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            launch { ScanSuccessChime.playDing(context) }

            morphFill.snapTo(0f)
            pulseScale.snapTo(1f)
            rippleProgress.snapTo(0f)
            tickProgress.snapTo(0f)

            launch {
                morphFill.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 230, easing = FastOutSlowInEasing),
                )
            }
            launch {
                pulseScale.animateTo(
                    targetValue = 1.15f,
                    animationSpec = tween(durationMillis = 125, easing = FastOutSlowInEasing),
                )
                pulseScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = 420f),
                )
            }
            launch {
                rippleProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
                )
            }

            delay(85L)
            tickProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
            delay(820L)
            onSuccessAnimationComplete()
        } else {
            morphFill.snapTo(0f)
            pulseScale.snapTo(1f)
            rippleProgress.snapTo(0f)
            tickProgress.snapTo(0f)
        }
    }

    val previewFile = remember(previewImagePath) {
        previewImagePath?.let { File(it) }?.takeIf { it.exists() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xD9100C0A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Captured photo backdrop with subtle scanning light sweep
        if (previewFile != null) {
            AsyncImage(
                model = previewFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB8120D0B)),
            )
            if (!isSuccess) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val beamY = size.height * (0.14f + 0.72f * beamProgress)
                    val bandH = 68.dp.toPx()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                GPAY_GREEN.copy(alpha = 0.14f),
                                GPAY_GREEN.copy(alpha = 0.34f),
                                Color.Transparent,
                            ),
                            startY = beamY - bandH * 0.5f,
                            endY = beamY + bandH * 0.5f,
                        ),
                        topLeft = Offset(0f, beamY - bandH * 0.5f),
                        size = Size(size.width, bandH),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Google Pay circular ring -> emerald check + double ripple
            Box(
                modifier = Modifier.size(168.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val baseRadius = 46.dp.toPx()
                    val strokePx = 6.dp.toPx()

                    val morph = morphFill.value.coerceIn(0f, 1f)
                    val scale = if (isSuccess) pulseScale.value else 1f
                    val ripple = rippleProgress.value.coerceIn(0f, 1f)
                    val tick = tickProgress.value.coerceIn(0f, 1f)
                    val ringRadius = (baseRadius * scale).coerceAtLeast(1f)

                    if (isSuccess && ripple > 0f && ripple < 1f) {
                        drawCircle(
                            color = GPAY_GREEN.copy(alpha = (1f - ripple) * 0.58f),
                            radius = baseRadius * (1f + 1.35f * ripple),
                            center = center,
                            style = Stroke(width = (3.5.dp.toPx() * (1f - 0.55f * ripple)).coerceAtLeast(1f)),
                        )
                        val r2 = ((ripple - 0.16f) / 0.84f).coerceIn(0f, 1f)
                        if (r2 > 0f) {
                            drawCircle(
                                color = GPAY_GREEN_SOFT.copy(alpha = (1f - r2) * 0.45f),
                                radius = baseRadius * (1f + 0.95f * r2),
                                center = center,
                                style = Stroke(width = (2.5.dp.toPx() * (1f - 0.5f * r2)).coerceAtLeast(1f)),
                            )
                        }
                    }

                    // Frosted dark circle backing while loading
                    val backingAlpha = if (isSuccess) 0.52f * (1f - morph) else 0.52f
                    if (backingAlpha > 0.01f) {
                        drawCircle(
                            color = Color(0xFF14100E).copy(alpha = backingAlpha),
                            radius = ringRadius + strokePx * 0.6f,
                            center = center,
                        )
                    }

                    // Subtle ring track
                    val trackAlpha = if (isSuccess) 0.22f * (1f - morph) else 0.22f
                    if (trackAlpha > 0.01f) {
                        drawCircle(
                            color = Color.White.copy(alpha = trackAlpha),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = strokePx),
                        )
                    }

                    if (!isSuccess) {
                        val activeArcColor = when {
                            colorCycle < 0.5f -> lerp(GPAY_TERRACOTTA, GPAY_AMBER, colorCycle * 2f)
                            else -> lerp(GPAY_AMBER, GPAY_GREEN, (colorCycle - 0.5f) * 2f)
                        }
                        drawArc(
                            color = activeArcColor,
                            startAngle = spinAngle - 90f,
                            sweepAngle = sweepBreath,
                            useCenter = false,
                            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                            size = Size(ringRadius * 2f, ringRadius * 2f),
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    } else {
                        // Solid green outer ring + radial emerald fill morph
                        drawCircle(
                            color = GPAY_GREEN.copy(alpha = morph * 0.28f),
                            radius = ringRadius * 1.18f,
                            center = center,
                        )
                        val fillRadius = ((ringRadius + strokePx * 0.5f) * (0.22f + 0.78f * morph)).coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(GPAY_GREEN, GPAY_GREEN_DEEP),
                                center = Offset(center.x - fillRadius * 0.25f, center.y - fillRadius * 0.25f),
                                radius = fillRadius * 1.45f,
                            ),
                            radius = fillRadius,
                            center = center,
                            alpha = morph,
                        )
                    }

                    if (isSuccess && tick > 0.01f) {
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
                            color = Color.White,
                            style = Stroke(
                                width = (ringRadius * 0.165f).coerceAtLeast(4.5.dp.toPx()),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xCC1A1412),
            ) {
                AnimatedContent(
                    targetState = titleText to subtitleText,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "scanOverlayText",
                ) { (title, subtitle) ->
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                        if (subtitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.84f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
