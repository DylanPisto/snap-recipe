package com.recipesnap.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.recipesnap.app.data.scanner.BackgroundScanQueueState

private val BANNER_GREEN = Color(0xFF34A853)
private val BANNER_GREEN_SOFT = Color(0xFF81C995)

/**
 * Compact live progress banner shown inside Unorganized views while recipes are being
 * scanned and saved in the background (or briefly if any scan failed).
 */
@Composable
fun BackgroundScanProgressBanner(
    state: BackgroundScanQueueState,
    onDismiss: () -> Unit,
    darkOverlayStyle: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!state.hasBannerContent) return

    val animatedProgress by animateFloatAsState(
        targetValue = state.progressFraction,
        animationSpec = tween(durationMillis = 320),
        label = "bgScanBannerProgress",
    )

    val containerColor = when {
        darkOverlayStyle && state.isWorking -> Color(0xCC161B17)
        darkOverlayStyle -> Color(0xCC2A1514)
        state.isWorking -> Color(0xFFEAF7EE)
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val borderColor = when {
        darkOverlayStyle && state.isWorking -> BANNER_GREEN_SOFT.copy(alpha = 0.42f)
        darkOverlayStyle -> Color(0xFFFFB4AB).copy(alpha = 0.45f)
        state.isWorking -> BANNER_GREEN.copy(alpha = 0.3f)
        else -> MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
    }
    val titleColor = when {
        darkOverlayStyle -> Color.White
        state.isWorking -> Color(0xFF144222)
        else -> MaterialTheme.colorScheme.onErrorContainer
    }
    val subtitleColor = when {
        darkOverlayStyle -> Color.White.copy(alpha = 0.78f)
        state.isWorking -> Color(0xFF285C37)
        else -> MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.82f)
    }
    val accentColor = when {
        darkOverlayStyle && state.isWorking -> BANNER_GREEN_SOFT
        state.isWorking -> BANNER_GREEN
        darkOverlayStyle -> Color(0xFFFFB4AB)
        else -> MaterialTheme.colorScheme.error
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (darkOverlayStyle) 4.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isWorking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = accentColor,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    val headline = if (state.isWorking) {
                        val total = state.totalInBatch.coerceAtLeast(state.activeCount)
                        if (total <= 1) {
                            "Scanning recipe in background..."
                        } else {
                            "Scanning in background (${state.finishedCount}/$total)"
                        }
                    } else {
                        val noun = if (state.failedCount == 1) "photo" else "photos"
                        "${state.failedCount} $noun couldn't be read"
                    }

                    val subtitle = if (state.isWorking) {
                        when {
                            state.lastSavedTitle != null ->
                                "Saved \"${state.lastSavedTitle}\" • ${state.activeCount} left"
                            state.pendingCount > 0 ->
                                "Processing ${state.processingCount} now • ${state.pendingCount} queued"
                            else ->
                                "Extracting ingredients & method..."
                        }
                    } else {
                        state.lastErrorMessage ?: "Try brighter lighting or a closer shot."
                    }

                    Text(
                        text = headline,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!state.isWorking) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss",
                            tint = titleColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            if (state.isWorking) {
                Spacer(modifier = Modifier.height(8.dp))
                val trackColor = if (darkOverlayStyle) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    BANNER_GREEN.copy(alpha = 0.16f)
                }
                if (state.finishedCount > 0) {
                    LinearProgressIndicator(
                        progress = { animatedProgress.coerceIn(0.05f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = accentColor,
                        trackColor = trackColor,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = accentColor,
                        trackColor = trackColor,
                    )
                }
            }
        }
    }
}
