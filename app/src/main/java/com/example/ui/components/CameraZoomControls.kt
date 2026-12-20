package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalGeoLensColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class EffectiveCameraZoomRange(
    val minZoom: Float,
    val maxZoom: Float,
    val useSoftwareZoom: Boolean,
)

/**
 * Pure zoom calculation helpers for the live CameraX viewfinder.
 */
object CameraZoomMath {
    const val SOFTWARE_MIN_ZOOM = 1f
    const val SOFTWARE_MAX_ZOOM = 4f
    const val DOUBLE_TAP_CAMERA_ZOOM = 2f

    fun resolveEffectiveZoomRange(
        hardwareMinZoom: Float,
        hardwareMaxZoom: Float,
    ): EffectiveCameraZoomRange {
        val safeMin = if (hardwareMinZoom.isFinite() && hardwareMinZoom > 0f) hardwareMinZoom else 1f
        val safeMax = if (hardwareMaxZoom.isFinite() && hardwareMaxZoom >= safeMin) hardwareMaxZoom else safeMin
        return if (safeMax > safeMin + 0.05f) {
            EffectiveCameraZoomRange(
                minZoom = safeMin,
                maxZoom = safeMax,
                useSoftwareZoom = false,
            )
        } else {
            EffectiveCameraZoomRange(
                minZoom = SOFTWARE_MIN_ZOOM,
                maxZoom = SOFTWARE_MAX_ZOOM,
                useSoftwareZoom = true,
            )
        }
    }

    fun clampCameraZoom(zoom: Float, minZoom: Float, maxZoom: Float): Float {
        val safeMin = if (minZoom.isFinite() && minZoom > 0f) minZoom else 1f
        val safeMax = if (maxZoom.isFinite() && maxZoom >= safeMin) maxZoom else safeMin
        if (!zoom.isFinite()) return safeMin
        return zoom.coerceIn(safeMin, safeMax)
    }

    fun stepCameraZoomIn(currentZoom: Float, minZoom: Float, maxZoom: Float): Float {
        val safeCurrent = clampCameraZoom(currentZoom, minZoom, maxZoom)
        val delta = when {
            safeCurrent < 1f -> 1f - safeCurrent
            safeCurrent < 2f -> 0.5f
            safeCurrent < 4f -> 1f
            else -> max(1f, (maxZoom - minZoom) * 0.15f)
        }
        val snapped = ((safeCurrent + delta) * 10f).roundToInt() / 10f
        return clampCameraZoom(snapped, minZoom, maxZoom)
    }

    fun stepCameraZoomOut(currentZoom: Float, minZoom: Float, maxZoom: Float): Float {
        val safeCurrent = clampCameraZoom(currentZoom, minZoom, maxZoom)
        val delta = when {
            safeCurrent <= 1f -> safeCurrent - minZoom
            safeCurrent <= 2f -> 0.5f
            safeCurrent <= 4f -> 1f
            else -> max(1f, (maxZoom - minZoom) * 0.15f)
        }
        val snapped = ((safeCurrent - delta) * 10f).roundToInt() / 10f
        return clampCameraZoom(snapped, minZoom, maxZoom)
    }

    fun toggleDoubleTapCameraZoom(
        currentZoom: Float,
        minZoom: Float,
        maxZoom: Float,
    ): Float {
        val safeCurrent = clampCameraZoom(currentZoom, minZoom, maxZoom)
        val baseZoom = clampCameraZoom(1f, minZoom, maxZoom)
        val targetZoom = clampCameraZoom(DOUBLE_TAP_CAMERA_ZOOM, minZoom, maxZoom)
        return if (safeCurrent > baseZoom + 0.18f) {
            baseZoom
        } else {
            targetZoom
        }
    }

    fun buildZoomPresets(minZoom: Float, maxZoom: Float): List<Float> {
        val safeMin = if (minZoom.isFinite() && minZoom > 0f) minZoom else 1f
        val safeMax = if (maxZoom.isFinite() && maxZoom >= safeMin) maxZoom else safeMin
        return buildList {
            if (safeMin <= 0.75f) add((safeMin * 10f).roundToInt() / 10f)
            add(1.0f)
            if (safeMax >= 2.0f) {
                add(2.0f)
            } else if (safeMax >= 1.35f) {
                add((safeMax * 10f).roundToInt() / 10f)
            }
            if (safeMax >= 4.0f) add(4.0f)
        }.distinct()
    }

    fun formatCameraZoom(zoom: Float): String {
        val safe = if (zoom.isFinite()) zoom else 1f
        val rounded = (safe * 10f).roundToInt() / 10f
        return if (abs(rounded - rounded.roundToInt()) < 0.05f && rounded >= 1f) {
            String.format(Locale.US, "%.0fx", rounded)
        } else {
            String.format(Locale.US, "%.1fx", rounded)
        }
    }
}

/**
 * Floating translucent zoom magnification badge shown during touch-screen pinch or double-tap zoom.
 */
@Composable
fun CameraPinchZoomHudBadge(
    zoomRatio: Float,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = extended.hudScrim,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
            modifier = Modifier.testTag("camera_pinch_zoom_hud_badge"),
        ) {
            Text(
                text = String.format(Locale.US, "%.1fx", zoomRatio),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * Camera zoom control bar with Zoom Out (-), quick zoom preset chips,
 * live zoom level pill (toggles continuous zoom slider), and Zoom In (+).
 */
@Composable
fun CameraZoomControlBar(
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    showSlider: Boolean,
    onToggleSlider: () -> Unit,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val supportsZoom = maxZoom > minZoom + 0.05f
    if (!supportsZoom) return

    val zoomPresets = remember(minZoom, maxZoom) {
        CameraZoomMath.buildZoomPresets(minZoom, maxZoom)
    }
    val canZoomOut = currentZoom > minZoom + 0.02f
    val canZoomIn = currentZoom < maxZoom - 0.02f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AnimatedVisibility(
            visible = showSlider,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = extended.hudScrim,
                border = BorderStroke(1.dp, extended.hudBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = CameraZoomMath.formatCameraZoom(minZoom),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = currentZoom.coerceIn(minZoom, maxZoom),
                        onValueChange = onZoomChange,
                        valueRange = minZoom..maxZoom,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("camera_zoom_slider"),
                    )
                    Text(
                        text = CameraZoomMath.formatCameraZoom(maxZoom),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = extended.hudScrim,
            border = BorderStroke(1.dp, extended.hudBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Zoom Out (-)
                IconButton(
                    onClick = {
                        onZoomChange(CameraZoomMath.stepCameraZoomOut(currentZoom, minZoom, maxZoom))
                    },
                    enabled = canZoomOut,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("camera_zoom_out_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomOut,
                        contentDescription = stringResource(R.string.cd_zoom_out),
                        tint = if (canZoomOut) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Preset Zoom Pills
                zoomPresets.forEach { preset ->
                    val isActive = abs(currentZoom - preset) < 0.18f
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(34.dp)
                            .clip(CircleShape)
                            .clickable {
                                onZoomChange(preset.coerceIn(minZoom, maxZoom))
                            }
                            .testTag("zoom_${preset}x_button"),
                        shape = CircleShape,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = CameraZoomMath.formatCameraZoom(preset),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }

                // Live Zoom Readout Pill (toggles fine zoom slider)
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleSlider)
                        .testTag("camera_zoom_level_badge"),
                    shape = CircleShape,
                    color = if (showSlider) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (showSlider) MaterialTheme.colorScheme.primary else extended.hudBorder,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fx", currentZoom),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (showSlider) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }

                // Zoom In (+)
                IconButton(
                    onClick = {
                        onZoomChange(CameraZoomMath.stepCameraZoomIn(currentZoom, minZoom, maxZoom))
                    },
                    enabled = canZoomIn,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("camera_zoom_in_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = stringResource(R.string.cd_zoom_in),
                        tint = if (canZoomIn) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
