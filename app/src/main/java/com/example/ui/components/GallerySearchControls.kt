package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CoordinateSearchFilter
import com.example.data.CoordinateSearchRadius
import com.example.data.GallerySearchEngine
import com.example.data.GallerySearchScope
import com.example.data.GeoFormatters
import com.example.data.LocationFacetKind
import com.example.data.LocationFilterFacet
import com.example.ui.theme.LocalGeoLensColors
import java.util.Locale

@Composable
fun GalleryGeoSearchSection(
    searchQuery: String,
    searchScope: GallerySearchScope,
    locationFacets: List<LocationFilterFacet>,
    selectedLocationFacet: LocationFilterFacet?,
    explicitCoordinateFilter: CoordinateSearchFilter?,
    activeCoordinateCenter: CoordinateSearchFilter?,
    coordinateSearchRadius: CoordinateSearchRadius,
    currentCoordinates: Pair<Double, Double>?,
    matchedCount: Int,
    totalCount: Int,
    onSearchQueryChange: (String) -> Unit,
    onSearchScopeChange: (GallerySearchScope) -> Unit,
    onToggleLocationFacet: (LocationFilterFacet) -> Unit,
    onApplyCoordinateFilter: (Double, Double, CoordinateSearchRadius) -> Unit,
    onRadiusChange: (CoordinateSearchRadius) -> Unit,
    onClearCoordinateFilter: () -> Unit,
    onClearAllFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    var showCoordinatePanel by remember { mutableStateOf(false) }

    val inlineCoordinateDetected = remember(searchQuery, searchScope) {
        (searchScope == GallerySearchScope.ALL || searchScope == GallerySearchScope.COORDINATES) &&
            GallerySearchEngine.parseCoordinatePair(searchQuery) != null
    }
    val hasActiveCoordFilter = explicitCoordinateFilter != null || inlineCoordinateDetected

    val placeholderRes = when (searchScope) {
        GallerySearchScope.ALL -> R.string.search_gallery_hint
        GallerySearchScope.CITY -> R.string.search_gallery_hint_city
        GallerySearchScope.REGION -> R.string.search_gallery_hint_region
        GallerySearchScope.COORDINATES -> R.string.search_gallery_hint_coords
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Unified Search Field + Coordinates Panel Trigger
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gallery_search_input"),
            placeholder = {
                Text(
                    text = stringResource(placeholderRes),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (hasActiveCoordFilter || searchScope == GallerySearchScope.COORDINATES) {
                        Icons.Rounded.MyLocation
                    } else if (searchScope == GallerySearchScope.CITY) {
                        Icons.Rounded.LocationCity
                    } else if (searchScope == GallerySearchScope.REGION) {
                        Icons.Rounded.Public
                    } else {
                        Icons.Rounded.Search
                    },
                    contentDescription = null,
                    tint = if (hasActiveCoordFilter) {
                        extended.gpsLock
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.testTag("gallery_search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_gallery_clear_search),
                            )
                        }
                    }
                    IconButton(
                        onClick = { showCoordinatePanel = !showCoordinatePanel },
                        modifier = Modifier.testTag("gallery_coordinate_filter_toggle"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.cd_gallery_coord_filter),
                            tint = if (showCoordinatePanel || explicitCoordinateFilter != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = if (hasActiveCoordFilter) {
                    extended.gpsLock
                } else {
                    MaterialTheme.colorScheme.primary
                },
                unfocusedBorderColor = if (hasActiveCoordFilter) {
                    extended.gpsLock.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
        )

        // Search Scope Selector Row: All / City / Region / Coords
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GallerySearchScope.entries.forEach { scope ->
                val selected = searchScope == scope
                val icon = when (scope) {
                    GallerySearchScope.ALL -> Icons.Rounded.Search
                    GallerySearchScope.CITY -> Icons.Rounded.LocationCity
                    GallerySearchScope.REGION -> Icons.Rounded.Public
                    GallerySearchScope.COORDINATES -> Icons.Rounded.MyLocation
                }
                FilterChip(
                    selected = selected,
                    onClick = {
                        onSearchScopeChange(scope)
                        if (scope == GallerySearchScope.COORDINATES) {
                            showCoordinatePanel = true
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(
                            text = scope.label,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = extended.gpsLock,
                        selectedLeadingIconColor = extended.gpsLock,
                    ),
                    modifier = Modifier.testTag("gallery_scope_${scope.name.lowercase()}"),
                )
            }
        }

        // Expandable Specific Coordinates + Radius Filter Panel
        AnimatedVisibility(
            visible = showCoordinatePanel,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            CoordinateFilterPanel(
                activeFilter = explicitCoordinateFilter,
                selectedRadius = coordinateSearchRadius,
                currentCoordinates = currentCoordinates,
                onApply = { lat, lng, radius ->
                    onApplyCoordinateFilter(lat, lng, radius)
                    showCoordinatePanel = false
                },
                onRadiusChange = onRadiusChange,
                onClear = {
                    onClearCoordinateFilter()
                    showCoordinatePanel = false
                },
            )
        }

        // Quick-Tap Saved Cities & Regions Chips
        if (locationFacets.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                locationFacets.forEach { facet ->
                    val isSelected = selectedLocationFacet != null &&
                        selectedLocationFacet.kind == facet.kind &&
                        selectedLocationFacet.name.equals(facet.name, ignoreCase = true)
                    val icon = when (facet.kind) {
                        LocationFacetKind.CITY -> Icons.Rounded.LocationCity
                        LocationFacetKind.REGION -> Icons.Rounded.Public
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { onToggleLocationFacet(facet) },
                        leadingIcon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                        },
                        label = {
                            Text(
                                text = "${facet.name} (${facet.count})",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag(
                            "gallery_place_chip_${facet.kind.name.lowercase()}_${facet.name.lowercase().replace(' ', '_')}",
                        ),
                    )
                }
            }
        }

        // Active Coordinate Proximity / Location Filter Status Banner
        if (activeCoordinateCenter != null || selectedLocationFacet != null || searchQuery.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gallery_active_filter_banner"),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (activeCoordinateCenter != null) {
                        extended.gpsLock.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val summary = buildString {
                            append("$matchedCount of $totalCount")
                            if (activeCoordinateCenter != null) {
                                append("  •  Within ${activeCoordinateCenter.radius.label} of ")
                                append(
                                    GeoFormatters.formatDecimalPair(
                                        activeCoordinateCenter.latitude,
                                        activeCoordinateCenter.longitude,
                                    ),
                                )
                            } else if (selectedLocationFacet != null) {
                                val kindLabel = if (selectedLocationFacet.kind == LocationFacetKind.CITY) {
                                    "City"
                                } else {
                                    "Region"
                                }
                                append("  •  $kindLabel: ${selectedLocationFacet.name}")
                            }
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (activeCoordinateCenter != null) {
                                extended.gpsLock
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.gallery_coord_clear),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onClearAllFilters() }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("gallery_banner_clear_button"),
                        )
                    }

                    // Quick inline radius picker when coordinate search is active
                    if (activeCoordinateCenter != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CoordinateSearchRadius.entries.forEach { radiusOption ->
                                val selected = activeCoordinateCenter.radius == radiusOption
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { onRadiusChange(radiusOption) }
                                        .testTag("gallery_inline_radius_${radiusOption.name.lowercase()}"),
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) {
                                        extended.gpsLock.copy(alpha = 0.22f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) extended.gpsLock else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                ) {
                                    Text(
                                        text = radiusOption.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) {
                                            extended.gpsLock
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoordinateFilterPanel(
    activeFilter: CoordinateSearchFilter?,
    selectedRadius: CoordinateSearchRadius,
    currentCoordinates: Pair<Double, Double>?,
    onApply: (Double, Double, CoordinateSearchRadius) -> Unit,
    onRadiusChange: (CoordinateSearchRadius) -> Unit,
    onClear: () -> Unit,
) {
    val extended = LocalGeoLensColors.current
    var latInput by remember {
        mutableStateOf(
            activeFilter?.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty(),
        )
    }
    var lngInput by remember {
        mutableStateOf(
            activeFilter?.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty(),
        )
    }
    var draftRadius by remember(selectedRadius) { mutableStateOf(selectedRadius) }
    var showValidationError by remember { mutableStateOf(false) }

    LaunchedEffect(activeFilter) {
        if (activeFilter != null) {
            latInput = String.format(Locale.US, "%.6f", activeFilter.latitude)
            lngInput = String.format(Locale.US, "%.6f", activeFilter.longitude)
            draftRadius = activeFilter.radius
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gallery_coordinate_filter_panel"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, extended.gpsLock.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        tint = extended.gpsLock,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.gallery_coord_filter_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (currentCoordinates != null) {
                    FilledTonalButton(
                        onClick = {
                            val (lat, lng) = currentCoordinates
                            latInput = String.format(Locale.US, "%.6f", lat)
                            lngInput = String.format(Locale.US, "%.6f", lng)
                            showValidationError = false
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("gallery_coord_use_current_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.gallery_coord_use_current),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = latInput,
                    onValueChange = { raw ->
                        val parsedPair = GallerySearchEngine.parseCoordinatePair(raw)
                        if (parsedPair != null) {
                            latInput = String.format(Locale.US, "%.6f", parsedPair.first)
                            lngInput = String.format(Locale.US, "%.6f", parsedPair.second)
                        } else {
                            latInput = raw
                        }
                        showValidationError = false
                    },
                    label = { Text(stringResource(R.string.gallery_coord_lat_label)) },
                    placeholder = { Text("12.9716") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gallery_coord_lat_input"),
                )
                OutlinedTextField(
                    value = lngInput,
                    onValueChange = { raw ->
                        val parsedPair = GallerySearchEngine.parseCoordinatePair(raw)
                        if (parsedPair != null) {
                            latInput = String.format(Locale.US, "%.6f", parsedPair.first)
                            lngInput = String.format(Locale.US, "%.6f", parsedPair.second)
                        } else {
                            lngInput = raw
                        }
                        showValidationError = false
                    },
                    label = { Text(stringResource(R.string.gallery_coord_lng_label)) },
                    placeholder = { Text("-122.4194") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gallery_coord_lng_input"),
                )
            }

            if (showValidationError) {
                Text(
                    text = stringResource(R.string.gallery_coord_invalid),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.gallery_coord_radius_label),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CoordinateSearchRadius.entries.forEach { option ->
                        val selected = draftRadius == option
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draftRadius = option
                                onRadiusChange(option)
                            },
                            label = {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier.testTag("gallery_coord_radius_${option.name.lowercase()}"),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        latInput = ""
                        lngInput = ""
                        showValidationError = false
                        onClear()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gallery_coord_clear_button"),
                ) {
                    Text(stringResource(R.string.gallery_coord_clear))
                }
                Button(
                    onClick = {
                        val lat = latInput.trim().toDoubleOrNull()
                        val lng = lngInput.trim().toDoubleOrNull()
                        if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                            showValidationError = false
                            onApply(lat, lng, draftRadius)
                        } else {
                            showValidationError = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("gallery_coord_apply_button"),
                ) {
                    Text(stringResource(R.string.gallery_coord_apply))
                }
            }
        }
    }
}
