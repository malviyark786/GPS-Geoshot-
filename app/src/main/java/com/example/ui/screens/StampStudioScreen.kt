package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Grid3x3
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.CoordinateFormat
import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.StampStyle
import com.example.data.TimestampFormat
import com.example.data.UnitSystem
import com.example.firebase.CloudSyncUiState
import com.example.ui.components.LiveStampOverlay
import com.example.ui.components.MonetizationAndPrivacySettingsSection
import com.example.ui.theme.LocalGeoLensColors
import com.example.viewmodel.GeoLensViewModel

@Composable
fun StampStudioScreen(
    viewModel: GeoLensViewModel,
    isSignedIn: Boolean = true,
    isConnectingGoogle: Boolean = false,
    isDeletingAccount: Boolean = false,
    userDisplayName: String = "",
    userEmail: String = "",
    onSignInWithGoogle: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val config by viewModel.stampConfig.collectAsStateWithLifecycle()
    val cameraControls by viewModel.cameraControls.collectAsStateWithLifecycle()
    val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()
    val isManualSyncing by viewModel.isManualSyncing.collectAsStateWithLifecycle()
    val headerDate = remember { GeoFormatters.formatHeaderDate(System.currentTimeMillis()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.startClockTicker()
                Lifecycle.Event.ON_PAUSE -> viewModel.stopClockTicker()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.startClockTicker()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopClockTicker()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Header with Date stamp right below GPS GeoShot app name
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = headerDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.studio_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.studio_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Live Interactive Topographic Preview Card (scoped collector avoids recomposing the entire screen every 1s)
            LiveStampStudioPreviewSection(
                viewModel = viewModel,
                config = config,
            )

            // Camera Framing & Smooth Capture Controls
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.studio_camera_section).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        ToggleRow(
                            icon = Icons.Rounded.Grid3x3,
                            title = stringResource(R.string.studio_grid_3x3_title),
                            subtitle = stringResource(R.string.studio_grid_3x3_subtitle),
                            checked = cameraControls.showGrid,
                            onCheckedChange = viewModel::setShowGrid,
                            testTag = "toggle_camera_grid_3x3",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.Straighten,
                            title = stringResource(R.string.studio_level_title),
                            subtitle = stringResource(R.string.studio_level_subtitle),
                            checked = cameraControls.showHorizonLevel,
                            onCheckedChange = viewModel::setShowHorizonLevel,
                            testTag = "toggle_camera_horizon_level",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.Vibration,
                            title = stringResource(R.string.studio_haptics_title),
                            subtitle = stringResource(R.string.studio_haptics_subtitle),
                            checked = cameraControls.hapticFeedbackEnabled,
                            onCheckedChange = viewModel::setHapticFeedbackEnabled,
                            testTag = "toggle_haptic_feedback",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.PhotoSizeSelectLarge,
                            title = stringResource(R.string.studio_auto_preview_title),
                            subtitle = stringResource(R.string.studio_auto_preview_subtitle),
                            checked = cameraControls.autoPreviewAfterCapture,
                            onCheckedChange = viewModel::setAutoPreviewAfterCapture,
                            testTag = "toggle_auto_preview_capture",
                        )
                    }
                }
            }

            // Cloud Sync & Account Card
            CloudSyncAccountCard(
                isSignedIn = isSignedIn,
                isConnectingGoogle = isConnectingGoogle,
                isDeletingAccount = isDeletingAccount,
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                cloudSyncState = cloudSyncState,
                isManualSyncing = isManualSyncing,
                onSignInWithGoogle = onSignInWithGoogle,
                onSyncNow = viewModel::syncAllToCloud,
                onSignOut = onSignOut,
                onDeleteAccount = onDeleteAccount,
            )

            // Stamp Style Selector
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.studio_style_section).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StampStyle.entries.forEach { style ->
                        val selected = config.style == style
                        Surface(
                            modifier = Modifier
                                .width(156.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { viewModel.setStampStyle(style) }
                                .testTag("stamp_style_${style.name.lowercase()}"),
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = style.label,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = style.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }

            // Format & Units Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.studio_format_section).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Coordinate Format",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CoordinateFormat.entries.forEach { fmt ->
                                    SegmentedOptionChip(
                                        label = fmt.label,
                                        selected = config.coordinateFormat == fmt,
                                        onClick = { viewModel.setCoordinateFormat(fmt) },
                                        testTag = "coord_format_${fmt.name.lowercase()}",
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Elevation & Accuracy Units",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                UnitSystem.entries.forEach { unit ->
                                    SegmentedOptionChip(
                                        label = unit.label,
                                        selected = config.unitSystem == unit,
                                        onClick = { viewModel.setUnitSystem(unit) },
                                        testTag = "unit_system_${unit.name.lowercase()}",
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Telemetry Fields Toggles
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.studio_fields_section).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        ToggleRow(
                            icon = Icons.Rounded.Layers,
                            title = "Locality & Plus Code",
                            subtitle = "Stamps local area, district, and offline Plus Code on photo",
                            checked = config.showRevenueDetails,
                            onCheckedChange = viewModel::setShowRevenueDetails,
                            testTag = "toggle_revenue_details",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.PinDrop,
                            title = "GPS Coordinates",
                            subtitle = "Latitude and longitude readout",
                            checked = config.showCoordinates,
                            onCheckedChange = viewModel::setShowCoordinates,
                            testTag = "toggle_coordinates",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.LocationOn,
                            title = "Street & City Address",
                            subtitle = "Reverse-geocoded location line",
                            checked = config.showAddress,
                            onCheckedChange = viewModel::setShowAddress,
                            testTag = "toggle_address",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.Height,
                            title = "Elevation / Altitude",
                            subtitle = "Meters or feet above sea level",
                            checked = config.showAltitude,
                            onCheckedChange = viewModel::setShowAltitude,
                            testTag = "toggle_altitude",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.Explore,
                            title = "Compass Bearing & Dial",
                            subtitle = "Live azimuth heading indicator",
                            checked = config.showCompass,
                            onCheckedChange = viewModel::setShowCompass,
                            testTag = "toggle_compass",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.MyLocation,
                            title = "GPS Accuracy",
                            subtitle = "Horizontal precision radius (±m)",
                            checked = config.showAccuracy,
                            onCheckedChange = viewModel::setShowAccuracy,
                            testTag = "toggle_accuracy",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.Schedule,
                            title = "Date & Timestamp",
                            subtitle = "Displays current date & time right below GPS GeoShot",
                            checked = config.showTimestamp,
                            onCheckedChange = viewModel::setShowTimestamp,
                            testTag = "toggle_timestamp",
                        )
                        if (config.showTimestamp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LiveTimestampSampleBadge(
                                    viewModel = viewModel,
                                    timestampFormat = config.timestampFormat,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TimestampFormat.entries.forEach { format ->
                                        val selected = config.timestampFormat == format
                                        Surface(
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { viewModel.setTimestampFormat(format) }
                                                .testTag("timestamp_format_${format.name.lowercase()}"),
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant
                                                },
                                            ),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = format.label,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    ),
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.AutoMirrored.Rounded.Label,
                            title = "Custom Project Tag",
                            subtitle = "Stamp a site or expedition header",
                            checked = config.showCustomTag,
                            onCheckedChange = viewModel::setShowCustomTag,
                            testTag = "toggle_custom_tag",
                        )

                        if (config.showCustomTag) {
                            OutlinedTextField(
                                value = config.customTag,
                                onValueChange = viewModel::setCustomTag,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 12.dp)
                                    .testTag("custom_tag_input"),
                                label = { Text(stringResource(R.string.studio_custom_tag_label)) },
                                placeholder = {
                                    Text(stringResource(R.string.studio_custom_tag_placeholder))
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                ),
                            )
                        }
                    }
                }
            }

            // Monetization, Rewarded Perks, GeoShot Premium (Coming Soon), Privacy Policy & AdMob 5-Format Diagnostics
            MonetizationAndPrivacySettingsSection()

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CloudSyncAccountCard(
    isSignedIn: Boolean,
    isConnectingGoogle: Boolean,
    isDeletingAccount: Boolean,
    userDisplayName: String,
    userEmail: String,
    cloudSyncState: CloudSyncUiState,
    isManualSyncing: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
) {
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    val isGuestMode = !isSignedIn || cloudSyncState is CloudSyncUiState.GuestLocalOnly
    val statusIcon = when (cloudSyncState) {
        is CloudSyncUiState.GuestLocalOnly -> Icons.Rounded.CloudOff
        is CloudSyncUiState.Synced -> Icons.Rounded.CloudDone
        is CloudSyncUiState.Syncing -> Icons.Rounded.CloudSync
        is CloudSyncUiState.Error -> Icons.Rounded.CloudOff
    }
    val statusColor = when (cloudSyncState) {
        is CloudSyncUiState.GuestLocalOnly -> MaterialTheme.colorScheme.onSurfaceVariant
        is CloudSyncUiState.Synced -> LocalGeoLensColors.current.gpsLock
        is CloudSyncUiState.Syncing -> MaterialTheme.colorScheme.primary
        is CloudSyncUiState.Error -> MaterialTheme.colorScheme.error
    }
    val statusText = when (cloudSyncState) {
        is CloudSyncUiState.GuestLocalOnly -> stringResource(R.string.cloud_guest_subtitle)
        is CloudSyncUiState.Synced -> {
            val count = cloudSyncState.syncedPhotoCount
            if (count == 1) "Cloud synced • 1 geo record" else "Cloud synced • $count geo records"
        }
        is CloudSyncUiState.Syncing -> "Connecting to Firebase Firestore…"
        is CloudSyncUiState.Error -> "Sync paused • ${cloudSyncState.message}"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.cloud_account_section).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cloud_account_card"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (isGuestMode) Icons.Rounded.CloudOff else Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = if (isGuestMode) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if (isGuestMode) {
                                stringResource(R.string.cloud_guest_title)
                            } else {
                                userDisplayName.ifBlank { stringResource(R.string.cloud_signed_in_as) }
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!isGuestMode && userEmail.isNotBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = statusColor,
                    )
                }

                if (isGuestMode) {
                    Button(
                        onClick = onSignInWithGoogle,
                        enabled = !isConnectingGoogle,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("cloud_connect_google_button"),
                    ) {
                        if (isConnectingGoogle) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudSync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isConnectingGoogle) {
                                stringResource(R.string.auth_signing_in)
                            } else {
                                stringResource(R.string.cloud_connect_google)
                            },
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onSyncNow,
                            enabled = !isManualSyncing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("cloud_sync_now_button"),
                        ) {
                            if (isManualSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.cloud_sync_now))
                        }

                        OutlinedButton(
                            onClick = onSignOut,
                            enabled = !isDeletingAccount,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = stringResource(R.string.cloud_sign_out),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.cloud_sign_out))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    TextButton(
                        onClick = { showDeleteAccountDialog = true },
                        enabled = !isDeletingAccount && !isManualSyncing,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("delete_cloud_account_button"),
                    ) {
                        if (isDeletingAccount) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.cloud_deleting_account))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.cloud_delete_account))
                        }
                    }
                }
            }
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(text = stringResource(R.string.cloud_delete_account_title))
            },
            text = {
                Text(text = stringResource(R.string.cloud_delete_account_message))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_delete_cloud_account_button"),
                ) {
                    Text(stringResource(R.string.cloud_delete_account_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAccountDialog = false },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cancel_delete_cloud_account_button"),
                ) {
                    Text(stringResource(R.string.rewarded_not_now_action))
                }
            },
        )
    }
}

@Composable
private fun StampPreviewBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val primary = MaterialTheme.colorScheme.primary
    val teal = LocalGeoLensColors.current.gpsLock

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(surfaceLow, surfaceHigh, surfaceLow),
                    ),
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val step = 28.dp.toPx()
                var x = step
                while (x < w) {
                    drawLine(
                        color = teal.copy(alpha = 0.08f),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1.dp.toPx(),
                    )
                    x += step
                }
                var y = step
                while (y < h) {
                    drawLine(
                        color = teal.copy(alpha = 0.08f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    y += step
                }
                // Stylized topographic contour rings
                drawCircle(
                    color = primary.copy(alpha = 0.14f),
                    radius = h * 0.65f,
                    center = Offset(w * 0.82f, h * 0.25f),
                    style = Stroke(1.2.dp.toPx()),
                )
                drawCircle(
                    color = primary.copy(alpha = 0.2f),
                    radius = h * 0.42f,
                    center = Offset(w * 0.82f, h * 0.25f),
                    style = Stroke(1.2.dp.toPx()),
                )
            }

            Text(
                text = "LIVE STAMP PREVIEW",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp),
            )

            content()
        }
    }
}

@Composable
private fun SegmentedOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

private val FallbackStudioPreviewPlusCode: String = GeoFormatters.encodePlusCode(12.971599, 77.594563)

@Composable
private fun LiveStampStudioPreviewSection(
    viewModel: GeoLensViewModel,
    config: StampConfig,
) {
    val liveTelemetry by viewModel.liveTelemetry.collectAsStateWithLifecycle()

    // Use real live GPS telemetry when locked; otherwise show realistic preview coordinates solely for the studio preview card
    val previewTelemetry = if (liveTelemetry.hasFix) {
        liveTelemetry
    } else {
        GpsTelemetry(
            latitude = 12.971599,
            longitude = 77.594563,
            altitudeMeters = 918.4,
            accuracyMeters = 4.2f,
            headingDegrees = if (liveTelemetry.hasCompassSensor) liveTelemetry.headingDegrees else 318f,
            hasCompassSensor = true,
            addressLine = "MG Road (Preview • Waiting for GPS)",
            localityLine = "Bengaluru Urban, Karnataka",
            villageOrWard = "Shanthala Nagar",
            talukOrSubDistrict = "Bengaluru North",
            district = "Bengaluru Urban",
            state = "Karnataka",
            postalCode = "560001",
            countryName = "India",
            plusCode = FallbackStudioPreviewPlusCode,
            timestampMillis = liveTelemetry.timestampMillis,
        )
    }

    StampPreviewBackdrop(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp),
    ) {
        LiveStampOverlay(
            telemetry = previewTelemetry,
            config = config,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun LiveTimestampSampleBadge(
    viewModel: GeoLensViewModel,
    timestampFormat: TimestampFormat,
) {
    val liveTelemetry by viewModel.liveTelemetry.collectAsStateWithLifecycle()
    val formattedTimestamp = remember(liveTelemetry.timestampMillis, timestampFormat) {
        GeoFormatters.formatTimestamp(liveTelemetry.timestampMillis, timestampFormat)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = formattedTimestamp,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
