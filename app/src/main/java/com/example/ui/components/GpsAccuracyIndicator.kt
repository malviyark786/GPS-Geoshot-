package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GeoFormatters
import com.example.data.GpsSignalQuality
import com.example.data.GpsTelemetry
import com.example.data.UnitSystem
import com.example.data.classifyGpsSignalQuality
import com.example.ui.theme.LocalGeoLensColors

@Composable
private fun gpsQualityColor(quality: GpsSignalQuality): Color {
    val extended = LocalGeoLensColors.current
    val target = when (quality) {
        GpsSignalQuality.EXCELLENT -> extended.gpsLock
        GpsSignalQuality.GOOD -> extended.gpsLock.copy(alpha = 0.88f)
        GpsSignalQuality.FAIR -> MaterialTheme.colorScheme.primary
        GpsSignalQuality.POOR -> MaterialTheme.colorScheme.error
        GpsSignalQuality.SEARCHING -> MaterialTheme.colorScheme.primary
        GpsSignalQuality.GPS_DISABLED -> MaterialTheme.colorScheme.error
        GpsSignalQuality.NO_PERMISSION -> MaterialTheme.colorScheme.error
    }
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 240),
        label = "gps_quality_color",
    )
    return animated
}

@Composable
private fun gpsQualityLabel(quality: GpsSignalQuality): String = when (quality) {
    GpsSignalQuality.EXCELLENT -> stringResource(R.string.gps_accuracy_excellent)
    GpsSignalQuality.GOOD -> stringResource(R.string.gps_accuracy_good)
    GpsSignalQuality.FAIR -> stringResource(R.string.gps_accuracy_fair)
    GpsSignalQuality.POOR -> stringResource(R.string.gps_accuracy_poor)
    GpsSignalQuality.SEARCHING -> stringResource(R.string.gps_accuracy_searching)
    GpsSignalQuality.GPS_DISABLED -> stringResource(R.string.gps_disabled_label)
    GpsSignalQuality.NO_PERMISSION -> stringResource(R.string.gps_no_permission)
}

@Composable
private fun gpsQualityHint(quality: GpsSignalQuality): String = when (quality) {
    GpsSignalQuality.EXCELLENT -> stringResource(R.string.gps_accuracy_hint_excellent)
    GpsSignalQuality.GOOD -> stringResource(R.string.gps_accuracy_hint_good)
    GpsSignalQuality.FAIR -> stringResource(R.string.gps_accuracy_hint_fair)
    GpsSignalQuality.POOR -> stringResource(R.string.gps_accuracy_hint_poor)
    GpsSignalQuality.SEARCHING -> stringResource(R.string.gps_accuracy_hint_searching)
    GpsSignalQuality.GPS_DISABLED -> stringResource(R.string.gps_accuracy_hint_disabled)
    GpsSignalQuality.NO_PERMISSION -> stringResource(R.string.gps_accuracy_hint_no_permission)
}

/**
 * Compact 4-bar ascending signal strength meter showing GPS precision at a glance.
 * Animates a subtle scanning wave while searching for a satellite lock.
 */
@Composable
fun GpsSignalBars(
    quality: GpsSignalQuality,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
    val infiniteTransition = rememberInfiniteTransition(label = "gps_bars_scan")
    val scanPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "gps_bars_scan_phase",
    )

    Canvas(
        modifier = modifier.size(width = 18.dp, height = 14.dp),
    ) {
        val barCount = 4
        val gap = 2.dp.toPx()
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
        val heightFractions = floatArrayOf(0.32f, 0.54f, 0.76f, 1.0f)

        for (index in 0 until barCount) {
            val barHeight = size.height * heightFractions[index]
            val x = index * (barWidth + gap)
            val y = size.height - barHeight

            val barColor = when (quality) {
                GpsSignalQuality.NO_PERMISSION,
                GpsSignalQuality.GPS_DISABLED,
                -> inactiveColor
                GpsSignalQuality.SEARCHING -> {
                    val distance = kotlin.math.abs(scanPhase - index)
                    val alpha = (1f - (distance * 0.55f)).coerceIn(0.22f, 0.95f)
                    accentColor.copy(alpha = alpha)
                }
                else -> {
                    if (index < quality.filledBars) accentColor else inactiveColor
                }
            }

            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = corner,
            )
        }
    }
}

/**
 * Compact visual GPS signal accuracy pill for the Camera viewfinder HUD.
 * Displays 4-bar signal meter + color-coded precision tier + ±accuracy radius.
 */
@Composable
fun GpsAccuracyIndicatorPill(
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean = true,
    telemetry: GpsTelemetry,
    unitSystem: UnitSystem,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val quality = classifyGpsSignalQuality(
        hasLocationPermission = hasLocationPermission,
        hasFix = telemetry.hasFix,
        accuracyMeters = telemetry.accuracyMeters,
        isGpsEnabled = isGpsEnabled,
    )
    val accentColor = gpsQualityColor(quality)
    val qualityLabel = gpsQualityLabel(quality)
    val accuracyText = if (hasLocationPermission && isGpsEnabled && telemetry.hasFix && telemetry.accuracyMeters != null) {
        GeoFormatters.formatAccuracy(telemetry.accuracyMeters, unitSystem)
    } else {
        null
    }

    val infiniteTransition = rememberInfiniteTransition(label = "gps_dot_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gps_dot_pulse_alpha",
    )

    val a11yDescription = buildString {
        append(stringResource(R.string.cd_gps_accuracy_indicator))
        append(": ")
        append(qualityLabel)
        if (accuracyText != null) {
            append(", ")
            append(accuracyText)
        }
    }

    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = a11yDescription }
            .testTag("gps_status_pill"),
        shape = RoundedCornerShape(999.dp),
        color = extended.hudScrim,
        border = BorderStroke(
            width = if (expanded || quality == GpsSignalQuality.EXCELLENT) 1.35.dp else 1.dp,
            color = accentColor.copy(alpha = if (expanded) 0.9f else 0.62f),
        ),
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .testTag("gps_accuracy_indicator"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (!hasLocationPermission || !isGpsEnabled) {
                Icon(
                    imageVector = Icons.Rounded.GpsOff,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            accentColor.copy(
                                alpha = if (quality == GpsSignalQuality.SEARCHING || quality == GpsSignalQuality.POOR) {
                                    pulseAlpha
                                } else {
                                    1f
                                },
                            ),
                        ),
                )
                GpsSignalBars(
                    quality = quality,
                    accentColor = accentColor,
                )
            }

            Text(
                text = qualityLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (accuracyText != null) {
                Text(
                    text = accuracyText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }

            if (hasLocationPermission && isGpsEnabled) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Expandable compact GPS precision readout card shown when the user taps the accuracy indicator.
 * Displays a 4-step visual precision gauge, live guidance, and a quick Refresh Fix action.
 */
@Composable
fun GpsAccuracyDetailCard(
    visible: Boolean,
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean = true,
    telemetry: GpsTelemetry,
    unitSystem: UnitSystem,
    onRefreshGps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val quality = classifyGpsSignalQuality(
        hasLocationPermission = hasLocationPermission,
        hasFix = telemetry.hasFix,
        accuracyMeters = telemetry.accuracyMeters,
        isGpsEnabled = isGpsEnabled,
    )
    val accentColor = gpsQualityColor(quality)
    val qualityLabel = gpsQualityLabel(quality)
    val guidanceText = gpsQualityHint(quality)

    AnimatedVisibility(
        visible = visible && hasLocationPermission && isGpsEnabled,
        enter = fadeIn(tween(160)) + expandVertically(tween(180)),
        exit = fadeOut(tween(130)) + shrinkVertically(tween(160)),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gps_accuracy_detail_card"),
            shape = RoundedCornerShape(16.dp),
            color = extended.hudScrim,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        GpsSignalBars(
                            quality = quality,
                            accentColor = accentColor,
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.gps_accuracy_panel_title),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val radiusSummary = if (telemetry.hasFix && telemetry.accuracyMeters != null) {
                                "$qualityLabel  •  ${GeoFormatters.formatAccuracy(telemetry.accuracyMeters, unitSystem)}"
                            } else {
                                qualityLabel
                            }
                            Text(
                                text = radiusSummary,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onRefreshGps)
                            .testTag("gps_accuracy_refresh_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, extended.hudBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh_gps),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(R.string.gps_accuracy_refresh_action),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                // 4-step segmented accuracy precision gauge (Weak -> Fair -> Good -> Precise)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val segmentColors = listOf(
                        MaterialTheme.colorScheme.error,
                        MaterialTheme.colorScheme.primary,
                        extended.gpsLock.copy(alpha = 0.85f),
                        extended.gpsLock,
                    )
                    for (step in 0 until 4) {
                        val filled = step < quality.filledBars
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (filled) {
                                        segmentColors[step]
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
                                    },
                                ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = guidanceText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (unitSystem == UnitSystem.METRIC) {
                                R.string.gps_accuracy_optimal_metric
                            } else {
                                R.string.gps_accuracy_optimal_imperial
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Compact HUD prompt shown when device GPS is turned off, offering a one-tap action to turn GPS on.
 */
@Composable
fun GpsDisabledPromptBanner(
    visible: Boolean,
    onTurnOnGps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
        exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gps_disabled_banner"),
            shape = RoundedCornerShape(16.dp),
            color = extended.hudScrim,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.72f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GpsOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.gps_disabled_banner_text),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onTurnOnGps)
                        .testTag("gps_turn_on_banner_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = stringResource(R.string.gps_turn_on_action),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

