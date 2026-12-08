package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CameraFlashMode
import com.example.ui.theme.LocalGeoLensColors

@Composable
fun CameraFlashTogglePill(
    flashMode: CameraFlashMode,
    hasFlashUnit: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val effectiveMode = if (hasFlashUnit) flashMode else CameraFlashMode.OFF
    val isActive = hasFlashUnit && effectiveMode != CameraFlashMode.OFF
    val label = flashModeLabel(effectiveMode)
    val accessibilityDesc = "${stringResource(R.string.cd_flash_mode)}: $label"

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .semantics { contentDescription = accessibilityDesc }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("camera_flash_button"),
        shape = RoundedCornerShape(999.dp),
        color = when {
            expanded -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            else -> extended.hudScrim
        },
        border = BorderStroke(
            width = if (expanded || isActive) 1.25.dp else 1.dp,
            color = when {
                expanded || isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                else -> extended.hudBorder
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = flashModeIcon(effectiveMode),
                contentDescription = null,
                tint = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
fun CameraFlashModeSelectorBar(
    visible: Boolean,
    selectedMode: CameraFlashMode,
    onSelectMode: (CameraFlashMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("camera_flash_selector_bar"),
            shape = RoundedCornerShape(16.dp),
            color = extended.hudScrim,
            border = BorderStroke(1.dp, extended.hudBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraFlashMode.entries.forEach { mode ->
                    val isSelected = mode == selectedMode
                    val label = flashModeLabel(mode)
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .semantics { selected = isSelected }
                            .clickable(role = Role.RadioButton) { onSelectMode(mode) }
                            .testTag("flash_mode_${mode.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = flashModeIcon(mode),
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(start = 6.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun flashModeIcon(mode: CameraFlashMode): ImageVector = when (mode) {
    CameraFlashMode.AUTO -> Icons.Rounded.FlashAuto
    CameraFlashMode.ON -> Icons.Rounded.FlashOn
    CameraFlashMode.OFF -> Icons.Rounded.FlashOff
}

@Composable
private fun flashModeLabel(mode: CameraFlashMode): String = when (mode) {
    CameraFlashMode.AUTO -> stringResource(R.string.flash_mode_auto)
    CameraFlashMode.ON -> stringResource(R.string.flash_mode_on)
    CameraFlashMode.OFF -> stringResource(R.string.flash_mode_off)
}
