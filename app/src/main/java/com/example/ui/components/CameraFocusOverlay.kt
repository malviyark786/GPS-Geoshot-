package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGeoLensColors
import kotlin.math.roundToInt

sealed interface CameraFocusState {
    data object Continuous : CameraFocusState
    data class Focusing(val offset: Offset, val persistentLock: Boolean = false) : CameraFocusState
    data class Locked(val offset: Offset, val persistentLock: Boolean = false) : CameraFocusState
    data class Failed(val offset: Offset) : CameraFocusState
}

@Composable
fun CameraFocusReticleOverlay(
    focusState: CameraFocusState,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val reticleSizeDp = 76.dp
    val halfPx = with(LocalDensity.current) { (reticleSizeDp / 2f).toPx() }

    val targetOffset: Offset? = when (focusState) {
        is CameraFocusState.Focusing -> focusState.offset
        is CameraFocusState.Locked -> focusState.offset
        is CameraFocusState.Failed -> focusState.offset
        CameraFocusState.Continuous -> null
    }

    var appeared by remember(targetOffset) { mutableStateOf(false) }
    LaunchedEffect(targetOffset) {
        appeared = targetOffset != null
    }

    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 1.38f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "focus_reticle_scale",
    )

    val pulseTransition = rememberInfiniteTransition(label = "focus_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(380),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "focus_pulse_alpha",
    )

    if (targetOffset != null) {
        val reticleColor: Color = when (focusState) {
            is CameraFocusState.Focusing -> MaterialTheme.colorScheme.primary
            is CameraFocusState.Locked -> extended.gpsLock
            is CameraFocusState.Failed -> MaterialTheme.colorScheme.error
            CameraFocusState.Continuous -> MaterialTheme.colorScheme.primary
        }

        val statusLabel: String = when (focusState) {
            is CameraFocusState.Focusing -> if (focusState.persistentLock) "LOCKING AF/AE" else "FOCUSING"
            is CameraFocusState.Locked -> if (focusState.persistentLock) "AF/AE LOCKED" else "AF LOCKED"
            is CameraFocusState.Failed -> "AF RETRY"
            CameraFocusState.Continuous -> ""
        }

        val effectiveAlpha = if (focusState is CameraFocusState.Focusing) pulseAlpha else 1f

        Column(
            modifier = modifier
                .offset {
                    IntOffset(
                        (targetOffset.x - halfPx).roundToInt(),
                        (targetOffset.y - halfPx).roundToInt(),
                    )
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(reticleSizeDp)
                    .scale(scale)
                    .alpha(effectiveAlpha),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cornerLen = w * 0.26f
                    val stroke = 2.2.dp.toPx()
                    val tick = 5.dp.toPx()

                    // Top-left bracket
                    drawLine(reticleColor, Offset(0f, 0f), Offset(cornerLen, 0f), stroke, StrokeCap.Round)
                    drawLine(reticleColor, Offset(0f, 0f), Offset(0f, cornerLen), stroke, StrokeCap.Round)

                    // Top-right bracket
                    drawLine(reticleColor, Offset(w, 0f), Offset(w - cornerLen, 0f), stroke, StrokeCap.Round)
                    drawLine(reticleColor, Offset(w, 0f), Offset(w, cornerLen), stroke, StrokeCap.Round)

                    // Bottom-left bracket
                    drawLine(reticleColor, Offset(0f, h), Offset(cornerLen, h), stroke, StrokeCap.Round)
                    drawLine(reticleColor, Offset(0f, h), Offset(0f, h - cornerLen), stroke, StrokeCap.Round)

                    // Bottom-right bracket
                    drawLine(reticleColor, Offset(w, h), Offset(w - cornerLen, h), stroke, StrokeCap.Round)
                    drawLine(reticleColor, Offset(w, h), Offset(w, h - cornerLen), stroke, StrokeCap.Round)

                    // Mid-edge precision ticks
                    drawLine(reticleColor, Offset(w / 2f, 0f), Offset(w / 2f, tick), 1.5.dp.toPx(), StrokeCap.Round)
                    drawLine(reticleColor, Offset(w / 2f, h), Offset(w / 2f, h - tick), 1.5.dp.toPx(), StrokeCap.Round)
                    drawLine(reticleColor, Offset(0f, h / 2f), Offset(tick, h / 2f), 1.5.dp.toPx(), StrokeCap.Round)
                    drawLine(reticleColor, Offset(w, h / 2f), Offset(w - tick, h / 2f), 1.5.dp.toPx(), StrokeCap.Round)

                    // Center dot
                    drawCircle(
                        color = reticleColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(w / 2f, h / 2f),
                    )
                }
            }

            if (statusLabel.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extended.hudScrim,
                    border = BorderStroke(1.dp, reticleColor.copy(alpha = 0.7f)),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = reticleColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun FocusModeStatusChip(
    focusState: CameraFocusState,
    continuousAfSupported: Boolean,
    onResetToContinuousAf: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val isPersistentLocked = (focusState as? CameraFocusState.Locked)?.persistentLock == true ||
        (focusState as? CameraFocusState.Focusing)?.persistentLock == true

    AnimatedVisibility(
        visible = continuousAfSupported || isPersistentLocked,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(150)),
        modifier = modifier,
    ) {
        val accentColor = when {
            isPersistentLocked -> MaterialTheme.colorScheme.primary
            focusState is CameraFocusState.Locked -> extended.gpsLock
            else -> extended.gpsLock
        }
        val label = when {
            isPersistentLocked -> "AF/AE LOCK • Tap for CAF"
            focusState is CameraFocusState.Focusing -> "AF Focusing…"
            focusState is CameraFocusState.Locked -> "AF Locked"
            else -> "CAF Auto-Focus"
        }

        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onResetToContinuousAf)
                .testTag("camera_focus_mode_chip"),
            shape = RoundedCornerShape(999.dp),
            color = extended.hudScrim,
            border = BorderStroke(
                width = 1.dp,
                color = if (isPersistentLocked) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                } else {
                    extended.hudBorder
                },
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = if (isPersistentLocked) {
                        Icons.Rounded.Lock
                    } else {
                        Icons.Rounded.CenterFocusStrong
                    },
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isPersistentLocked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                )
            }
        }
    }
}
