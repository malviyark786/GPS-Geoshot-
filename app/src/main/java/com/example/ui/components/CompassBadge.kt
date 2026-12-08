package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.UnitSystem
import com.example.ui.theme.LocalGeoLensColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CompassRoseDial(
    headingDegrees: Float,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLowest

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val radius = this.size.minDimension / 2f - 2.dp.toPx()
            val cx = center.x
            val cy = center.y

            // Dark circular dial face
            drawCircle(
                color = surfaceColor.copy(alpha = 0.72f),
                radius = radius,
                center = center,
            )
            // Outer rim
            drawCircle(
                color = onSurface.copy(alpha = 0.42f),
                radius = radius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )

            // 8 cardinal & intercardinal tick marks
            for (i in 0 until 8) {
                val angleRad = Math.toRadians((i * 45.0) - 90.0)
                val isCardinal = i % 2 == 0
                val innerR = radius * if (isCardinal) 0.74f else 0.84f
                val start = Offset(
                    cx + (cos(angleRad) * innerR).toFloat(),
                    cy + (sin(angleRad) * innerR).toFloat(),
                )
                val end = Offset(
                    cx + (cos(angleRad) * radius).toFloat(),
                    cy + (sin(angleRad) * radius).toFloat(),
                )
                drawLine(
                    color = if (i == 0) primary else onSurface.copy(alpha = 0.45f),
                    start = start,
                    end = end,
                    strokeWidth = if (i == 0) 2.2.dp.toPx() else 1.dp.toPx(),
                )
            }

            // Needle rotated to heading
            val rad = Math.toRadians((headingDegrees - 90f).toDouble())
            val tipX = cx + (cos(rad) * radius * 0.66f).toFloat()
            val tipY = cy + (sin(rad) * radius * 0.66f).toFloat()
            val tailX = cx - (cos(rad) * radius * 0.42f).toFloat()
            val tailY = cy - (sin(rad) * radius * 0.42f).toFloat()
            val perpRad = rad + Math.PI / 2.0
            val wingX = (cos(perpRad) * radius * 0.16f).toFloat()
            val wingY = (sin(perpRad) * radius * 0.16f).toFloat()

            val northNeedle = Path().apply {
                moveTo(tipX, tipY)
                lineTo(cx + wingX, cy + wingY)
                lineTo(cx - wingX, cy - wingY)
                close()
            }
            drawPath(northNeedle, color = primary)

            val southTail = Path().apply {
                moveTo(tailX, tailY)
                lineTo(cx + wingX, cy + wingY)
                lineTo(cx - wingX, cy - wingY)
                close()
            }
            drawPath(southTail, color = onSurface.copy(alpha = 0.65f))

            drawCircle(
                color = surfaceColor,
                radius = 2.dp.toPx(),
                center = center,
            )
        }
    }
}

@Composable
fun GpsStatusPill(
    hasLocationPermission: Boolean,
    telemetry: GpsTelemetry,
    unitSystem: UnitSystem,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val infiniteTransition = rememberInfiniteTransition(label = "gps_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gps_pulse_alpha",
    )

    val statusColor: Color
    val statusText: String
    val icon = when {
        !hasLocationPermission -> {
            statusColor = MaterialTheme.colorScheme.error
            statusText = stringResource(R.string.gps_no_permission)
            Icons.Rounded.GpsOff
        }
        telemetry.hasFix -> {
            statusColor = extended.gpsLock
            val acc = GeoFormatters.formatAccuracy(telemetry.accuracyMeters, unitSystem)
            statusText = "${stringResource(R.string.gps_locked)} $acc"
            Icons.Rounded.GpsFixed
        }
        else -> {
            statusColor = MaterialTheme.colorScheme.primary
            statusText = stringResource(R.string.gps_acquiring)
            Icons.Rounded.GpsNotFixed
        }
    }

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onActionClick)
            .testTag("gps_status_pill"),
        shape = RoundedCornerShape(999.dp),
        color = extended.hudScrim,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        statusColor.copy(
                            alpha = if (hasLocationPermission && !telemetry.hasFix) pulseAlpha else 1f,
                        ),
                    ),
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (hasLocationPermission) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh_gps),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
