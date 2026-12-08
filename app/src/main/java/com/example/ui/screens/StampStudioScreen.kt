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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.ads.AdMobTestDeviceHelper
import com.example.data.CoordinateFormat
import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.StampStyle
import com.example.data.SurveySearchRadius
import com.example.data.TimestampFormat
import com.example.data.UnitSystem
import com.example.ui.components.LiveStampOverlay
import com.example.ui.theme.LocalGeoLensColors
import com.example.viewmodel.GeoLensViewModel

@Composable
fun StampStudioScreen(
    viewModel: GeoLensViewModel,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val config by viewModel.stampConfig.collectAsStateWithLifecycle()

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

            // Header
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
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
                            icon = Icons.Rounded.Tag,
                            title = stringResource(R.string.survey_number_label),
                            subtitle = stringResource(R.string.survey_number_subtitle),
                            checked = config.showSurveyNumber,
                            onCheckedChange = viewModel::setShowSurveyNumber,
                            testTag = "toggle_survey_number",
                        )
                        if (config.showSurveyNumber) {
                            ToggleRow(
                                icon = Icons.Rounded.Public,
                                title = "Auto-Fetch Online Survey No.",
                                subtitle = "Queries BigDataCloud, Nominatim, Photon, Bhuvan State WMS, OSM Overpass & Custom GIS",
                                checked = config.autoFetchSurveyNumber,
                                onCheckedChange = viewModel::setAutoFetchSurveyNumber,
                                testTag = "toggle_auto_survey_number",
                            )
                            if (config.autoFetchSurveyNumber) {
                                Column(
                                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "GIS Search Radius",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        SurveySearchRadius.entries.forEach { radius ->
                                            SegmentedOptionChip(
                                                label = radius.label,
                                                selected = config.surveySearchRadius == radius,
                                                onClick = { viewModel.setSurveySearchRadius(radius) },
                                                testTag = "survey_radius_${radius.name.lowercase()}",
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                                ToggleRow(
                                    icon = Icons.Rounded.TravelExplore,
                                    title = "Plot / House Ref Fallback",
                                    subtitle = "Uses nearby mapped plot or parcel ref when official survey number is unavailable",
                                    checked = config.includePlotRefFallback,
                                    onCheckedChange = viewModel::setIncludePlotRefFallback,
                                    testTag = "toggle_plot_ref_fallback",
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = config.surveyNumber,
                                    onValueChange = viewModel::setSurveyNumber,
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .testTag("studio_survey_number_input"),
                                    label = {
                                        Text(
                                            if (config.autoFetchSurveyNumber) {
                                                "Manual Survey No."
                                            } else {
                                                stringResource(R.string.survey_number_label)
                                            },
                                        )
                                    },
                                    placeholder = {
                                        Text(stringResource(R.string.survey_number_placeholder))
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                )
                                OutlinedTextField(
                                    value = config.surveySubDivision,
                                    onValueChange = viewModel::setSurveySubDivision,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("studio_survey_subdiv_input"),
                                    label = { Text("Hissa / Sub") },
                                    placeholder = { Text("2B") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                )
                            }
                            OutlinedTextField(
                                value = config.surveyVillageOverride,
                                onValueChange = viewModel::setSurveyVillageOverride,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .testTag("studio_village_override_input"),
                                label = { Text("Village / Revenue Area Override (optional)") },
                                placeholder = { Text("Auto-filled from GPS") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                ),
                            )
                            OutlinedTextField(
                                value = config.customGisEndpoint,
                                onValueChange = viewModel::setCustomGisEndpoint,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .testTag("studio_custom_gis_input"),
                                label = { Text("Custom State GIS URL (WMS / ArcGIS, optional)") },
                                placeholder = { Text("https://.../MapServer or WMS URL") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                ),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            icon = Icons.Rounded.Layers,
                            title = "Overlap Revenue Area & Plus Code",
                            subtitle = "Stamps Village, Taluk, District and offline Plus Code on photo",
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
                            subtitle = "Overlays current date and exact time on photos",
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
                            icon = Icons.Rounded.Label,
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

            // AdMob Test Device Protection Card
            val context = LocalContext.current
            val deviceTestId = remember(context) {
                AdMobTestDeviceHelper.computeDeviceTestId(context).orEmpty()
            }
            var testDeviceEnabled by remember(context) {
                mutableStateOf(AdMobTestDeviceHelper.isThisDeviceMarkedAsTest(context))
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "ADMOB TEST DEVICE PROTECTION",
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
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ToggleRow(
                            icon = Icons.Rounded.Security,
                            title = "Use Test Ads on This Phone",
                            subtitle = "Prevents self-impressions and invalid traffic on your AdMob account",
                            checked = testDeviceEnabled,
                            onCheckedChange = { enabled ->
                                testDeviceEnabled = enabled
                                AdMobTestDeviceHelper.setThisDeviceMarkedAsTest(context, enabled)
                                Toast.makeText(
                                    context,
                                    if (enabled) "Test Ad mode enabled for this phone" else "Live Ad mode enabled",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            testTag = "toggle_admob_test_device",
                        )

                        if (deviceTestId.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                text = "AdMob Test Device Hash ID (add to strings.xml → admob_test_device_ids):",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = deviceTestId,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = LocalGeoLensColors.current.gpsLock,
                            )
                            OutlinedButton(
                                onClick = {
                                    val clipboard =
                                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("AdMob Test Device ID", deviceTestId),
                                    )
                                    Toast.makeText(
                                        context,
                                        "Test Device ID copied",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("copy_admob_test_device_id_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy Test Device ID",
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Copy Test Device ID")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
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
            .height(44.dp)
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

    val previewConfig = remember(config, previewTelemetry.autoSurveyNumber) {
        if (
            config.showSurveyNumber &&
            config.surveyNumber.isBlank() &&
            previewTelemetry.autoSurveyNumber.isBlank()
        ) {
            config.copy(surveyNumber = "142/2B")
        } else {
            config
        }
    }

    StampPreviewBackdrop(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp),
    ) {
        LiveStampOverlay(
            telemetry = previewTelemetry,
            config = previewConfig,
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
