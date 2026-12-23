package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.CoordinateFormat
import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.UnitSystem
import com.example.ui.theme.LocalGeoLensColors
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.floor

/**
 * Isolated-scope live viewfinder telemetry HUD displaying:
 * 1. Scrolling optical compass bearing tape with live azimuth & cardinal readout.
 * 2. Live GPS coordinate chip (tap to switch Decimal / DMS).
 * 3. Live altitude telemetry chip (tap to switch Metric / Imperial).
 *
 * Subscribes directly to [telemetryFlow] so high-frequency compass and GPS updates
 * never trigger recomposition of the parent CameraScreen or CameraX PreviewView.
 */
@Composable
fun LiveCameraTelemetryHud(
    visible: Boolean,
    compact: Boolean,
    telemetryFlow: StateFlow<GpsTelemetry>,
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean,
    coordinateFormat: CoordinateFormat,
    unitSystem: UnitSystem,
    onToggleCoordinateFormat: () -> Unit,
    onToggleUnitSystem: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(130)),
        modifier = modifier,
    ) {
        val telemetry by telemetryFlow.collectAsStateWithLifecycle()
        CameraTelemetryHudContent(
            telemetry = telemetry,
            compact = compact,
            hasLocationPermission = hasLocationPermission,
            isGpsEnabled = isGpsEnabled,
            coordinateFormat = coordinateFormat,
            unitSystem = unitSystem,
            onToggleCoordinateFormat = onToggleCoordinateFormat,
            onToggleUnitSystem = onToggleUnitSystem,
        )
    }
}

@Composable
private fun CameraTelemetryHudContent(
    telemetry: GpsTelemetry,
    compact: Boolean,
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean,
    coordinateFormat: CoordinateFormat,
    unitSystem: UnitSystem,
    onToggleCoordinateFormat: () -> Unit,
    onToggleUnitSystem: () -> Unit,
) {
    val extended = LocalGeoLensColors.current
    val hasLiveGps = hasLocationPermission && isGpsEnabled && telemetry.hasFix
    val coordsDisplay = if (hasLiveGps) {
        GeoFormatters.formatCoordinates(
            latitude = telemetry.latitude,
            longitude = telemetry.longitude,
            format = coordinateFormat,
        )
    } else if (!hasLocationPermission) {
        stringResource(R.string.gps_no_permission)
    } else if (!isGpsEnabled) {
        stringResource(R.string.gps_disabled_label)
    } else {
        stringResource(R.string.gps_acquiring)
    }

    val altitudeDisplay = if (hasLiveGps && telemetry.altitudeMeters != null) {
        GeoFormatters.formatAltitude(telemetry.altitudeMeters, unitSystem)
    } else {
        "—"
    }

    val compassText = remember(telemetry.headingDegrees) {
        GeoFormatters.formatCompass(telemetry.headingDegrees)
    }

    val formatShortLabel = if (coordinateFormat == CoordinateFormat.DECIMAL) "DEC" else "DMS"
    val coordsCd = stringResource(R.string.cd_viewfinder_coords_pill, coordsDisplay)
    val altitudeCd = stringResource(R.string.cd_viewfinder_altitude_pill, altitudeDisplay)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("camera_telemetry_hud"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 1. Optical Scrolling Compass Bearing Tape
        if (!compact) {
            CompassBearingTapeBar(
                headingDegrees = telemetry.headingDegrees,
                bearingLabel = compassText,
                hasCompassSensor = telemetry.hasCompassSensor,
            )
        }

        // 2. Live GPS Coordinates + Altitude Telemetry Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Live GPS Coordinate Overlay Pill (tap to toggle Decimal / DMS)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleCoordinateFormat)
                    .semantics { contentDescription = coordsCd }
                    .testTag("viewfinder_coords_pill"),
                shape = RoundedCornerShape(14.dp),
                color = extended.hudScrim,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasLiveGps) extended.gpsLock.copy(alpha = 0.45f) else extended.hudBorder,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        tint = if (hasLiveGps) extended.gpsLock else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = coordsDisplay,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.2.sp,
                        ),
                        color = if (hasLiveGps) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                    ) {
                        Text(
                            text = formatShortLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            // Live Altitude Telemetry Pill (tap to toggle Metric / Imperial)
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleUnitSystem)
                    .semantics { contentDescription = altitudeCd }
                    .testTag("viewfinder_altitude_pill"),
                shape = RoundedCornerShape(14.dp),
                color = extended.hudScrim,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasLiveGps && telemetry.altitudeMeters != null) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        extended.hudBorder
                    },
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terrain,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "ALT",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = altitudeDisplay,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (hasLiveGps && telemetry.altitudeMeters != null) {
                            extended.gpsLock
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // Compact inline compass pill when in short landscape mode (tape hidden)
            if (compact) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = extended.hudScrim,
                    border = BorderStroke(1.dp, extended.hudBorder),
                    modifier = Modifier.testTag("viewfinder_compass_compact_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Explore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = compassText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Optical horizontal compass bearing tape with smooth shortest-arc interpolation,
 * 5-degree minor ticks, 15-degree major ticks, and cardinal/intercardinal labels.
 */
@Composable
private fun CompassBearingTapeBar(
    headingDegrees: Float,
    bearingLabel: String,
    hasCompassSensor: Boolean,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val textMeasurer = rememberTextMeasurer()

    // Unwrap heading continuously so 359° -> 0° animates across the shortest arc without spinning backward
    var continuousHeading by remember { mutableFloatStateOf(headingDegrees) }
    LaunchedEffect(headingDegrees) {
        val normalizedTarget = ((headingDegrees % 360f) + 360f) % 360f
        val currentMod = ((continuousHeading % 360f) + 360f) % 360f
        var delta = normalizedTarget - currentMod
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        continuousHeading += delta
    }

    val animatedHeading by animateFloatAsState(
        targetValue = continuousHeading,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "compass_tape_heading",
    )

    val compassCd = stringResource(R.string.cd_viewfinder_compass_tape, bearingLabel)

    val cardinalLabelStyle = remember {
        TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
    val degreeLabelStyle = remember {
        TextStyle(
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = compassCd }
            .testTag("viewfinder_compass_tape"),
        shape = RoundedCornerShape(14.dp),
        color = extended.hudScrim,
        border = BorderStroke(1.dp, extended.hudBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left live azimuth readout pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Explore,
                    contentDescription = null,
                    tint = primaryColor,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (hasCompassSensor || headingDegrees != 0f) bearingLabel else "000° N",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            // Scrolling azimuth ruler canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val width = size.width
                    val height = size.height
                    val centerX = width / 2f
                    val halfFovDegrees = 65f
                    val pixelsPerDegree = width / (halfFovDegrees * 2f)

                    val startDeg = floor((animatedHeading - halfFovDegrees) / 5f).toInt() * 5
                    val endDeg = floor((animatedHeading + halfFovDegrees) / 5f).toInt() * 5 + 5

                    var deg = startDeg
                    while (deg <= endDeg) {
                        val x = centerX + (deg - animatedHeading) * pixelsPerDegree
                        if (x in 4f..(width - 4f)) {
                            val distRatio = (abs(x - centerX) / (width / 2f)).coerceIn(0f, 1f)
                            val edgeAlpha = (1f - distRatio * distRatio * 0.85f).coerceIn(0.12f, 1f)
                            val normalizedDeg = ((deg % 360) + 360) % 360

                            val isCardinal = normalizedDeg % 90 == 0
                            val isIntercardinal = normalizedDeg % 45 == 0 && !isCardinal
                            val isMajor = normalizedDeg % 15 == 0

                            val tickTop = height * 0.56f
                            val tickBottom = when {
                                isCardinal -> height * 0.94f
                                isIntercardinal -> height * 0.88f
                                isMajor -> height * 0.82f
                                else -> height * 0.74f
                            }
                            val tickColor = when {
                                normalizedDeg == 0 -> primaryColor.copy(alpha = edgeAlpha)
                                isCardinal -> Color.White.copy(alpha = edgeAlpha * 0.95f)
                                isMajor -> Color.White.copy(alpha = edgeAlpha * 0.65f)
                                else -> Color.White.copy(alpha = edgeAlpha * 0.35f)
                            }
                            drawLine(
                                color = tickColor,
                                start = Offset(x, tickTop),
                                end = Offset(x, tickBottom),
                                strokeWidth = if (isCardinal) 1.8.dp.toPx() else 1.dp.toPx(),
                                cap = StrokeCap.Round,
                            )

                            val label: String? = when (normalizedDeg) {
                                0 -> "N"
                                45 -> "NE"
                                90 -> "E"
                                135 -> "SE"
                                180 -> "S"
                                225 -> "SW"
                                270 -> "W"
                                315 -> "NW"
                                else -> if (normalizedDeg % 30 == 0) normalizedDeg.toString() else null
                            }

                            if (label != null) {
                                val style = if (isCardinal || isIntercardinal) {
                                    cardinalLabelStyle.copy(
                                        color = if (normalizedDeg == 0) {
                                            primaryColor.copy(alpha = edgeAlpha)
                                        } else if (isCardinal) {
                                            Color.White.copy(alpha = edgeAlpha)
                                        } else {
                                            Color.White.copy(alpha = edgeAlpha * 0.78f)
                                        },
                                    )
                                } else {
                                    degreeLabelStyle.copy(color = Color.White.copy(alpha = edgeAlpha * 0.55f))
                                }
                                val measured = textMeasurer.measure(text = label, style = style)
                                val textX = x - measured.size.width / 2f
                                val textY = (tickTop - measured.size.height - 1.dp.toPx()).coerceAtLeast(1f)
                                if (textX >= 0f && textX + measured.size.width <= width) {
                                    drawText(
                                        textLayoutResult = measured,
                                        topLeft = Offset(textX, textY),
                                    )
                                }
                            }
                        }
                        deg += 5
                    }

                    // Center amber lubber triangle & reticle hairline
                    val triHalf = 4.dp.toPx()
                    val triHeight = 4.5.dp.toPx()
                    val triPath = Path().apply {
                        moveTo(centerX, triHeight)
                        lineTo(centerX - triHalf, 0f)
                        lineTo(centerX + triHalf, 0f)
                        close()
                    }
                    drawPath(path = triPath, color = primaryColor)
                    drawLine(
                        color = primaryColor.copy(alpha = 0.75f),
                        start = Offset(centerX, triHeight),
                        end = Offset(centerX, height * 0.96f),
                        strokeWidth = 1.2.dp.toPx(),
                    )
                }
            }
        }
    }
}

/**
 * Subtle precision optical corner brackets drawn around the camera viewfinder frame.
 * Pure visual framing overlay — never intercepts touches.
 */
@Composable
fun CameraViewfinderCornerBrackets(
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.fillMaxSize()) {
        val insetX = 16.dp.toPx()
        val insetTop = 104.dp.toPx()
        val insetBottom = 188.dp.toPx()
        if (size.height <= insetTop + insetBottom + 48.dp.toPx()) return@Canvas

        val arm = 14.dp.toPx()
        val stroke = 1.4.dp.toPx()
        val bracketColor = Color.White.copy(alpha = 0.28f)
        val accentDot = primaryColor.copy(alpha = 0.55f)

        val left = insetX
        val right = size.width - insetX
        val top = insetTop
        val bottom = size.height - insetBottom

        // Top-left
        drawLine(bracketColor, Offset(left, top), Offset(left + arm, top), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left, top + arm), stroke, StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(right, top), Offset(right - arm, top), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + arm), stroke, StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(left, bottom), Offset(left + arm, bottom), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom), Offset(left, bottom - arm), stroke, StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(right, bottom), Offset(right - arm, bottom), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom), Offset(right, bottom - arm), stroke, StrokeCap.Round)

        // Subtle center optical crosshair ticks
        val cx = size.width / 2f
        val cy = (top + bottom) / 2f
        val gap = 6.dp.toPx()
        val tick = 5.dp.toPx()
        drawLine(accentDot, Offset(cx - gap - tick, cy), Offset(cx - gap, cy), 1.1.dp.toPx(), StrokeCap.Round)
        drawLine(accentDot, Offset(cx + gap, cy), Offset(cx + gap + tick, cy), 1.1.dp.toPx(), StrokeCap.Round)
        drawLine(accentDot, Offset(cx, cy - gap - tick), Offset(cx, cy - gap), 1.1.dp.toPx(), StrokeCap.Round)
        drawLine(accentDot, Offset(cx, cy + gap), Offset(cx, cy + gap + tick), 1.1.dp.toPx(), StrokeCap.Round)
    }
}
