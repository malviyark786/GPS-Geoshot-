package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.GallerySearchEngine
import com.example.data.GpsPhotoEntity
import com.example.service.PhotoShareExportHelper
import com.example.ui.components.GalleryGeoSearchSection
import com.example.ui.components.GalleryPhotoTile
import com.example.ui.theme.LocalGeoLensColors
import com.example.viewmodel.GalleryFilter
import com.example.viewmodel.GeoLensViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class PhotoDateGroup(
    val dateLabel: String,
    val photos: List<GpsPhotoEntity>,
)

internal fun groupPhotosByDate(
    photos: List<GpsPhotoEntity>,
    nowMillis: Long = System.currentTimeMillis(),
): List<PhotoDateGroup> {
    if (photos.isEmpty()) return emptyList()
    val calNow = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val todayYear = calNow.get(Calendar.YEAR)
    val todayDay = calNow.get(Calendar.DAY_OF_YEAR)

    val calYesterday = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val yesterdayYear = calYesterday.get(Calendar.YEAR)
    val yesterdayDay = calYesterday.get(Calendar.DAY_OF_YEAR)

    val dateFormatter = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    val grouped = LinkedHashMap<String, MutableList<GpsPhotoEntity>>()
    val photoCal = Calendar.getInstance()
    val reusableDate = Date()

    for (photo in photos) {
        photoCal.timeInMillis = photo.capturedAtMillis
        val year = photoCal.get(Calendar.YEAR)
        val day = photoCal.get(Calendar.DAY_OF_YEAR)
        val label = when {
            year == todayYear && day == todayDay -> "Today"
            year == yesterdayYear && day == yesterdayDay -> "Yesterday"
            else -> {
                reusableDate.time = photo.capturedAtMillis
                dateFormatter.format(reusableDate)
            }
        }
        grouped.getOrPut(label) { mutableListOf() }.add(photo)
    }

    return grouped.entries.map { (label, list) -> PhotoDateGroup(label, list) }
}

@Composable
fun GalleryScreen(
    viewModel: GeoLensViewModel,
    onOpenPhotoDetail: (Long) -> Unit,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    val searchResult by viewModel.gallerySearchResult.collectAsStateWithLifecycle()
    val filteredPhotos = searchResult.photos
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchScope by viewModel.searchScope.collectAsStateWithLifecycle()
    val activeFilter by viewModel.galleryFilter.collectAsStateWithLifecycle()
    val locationFacets by viewModel.locationFacets.collectAsStateWithLifecycle()
    val selectedLocationFacet by viewModel.selectedLocationFacet.collectAsStateWithLifecycle()
    val explicitCoordinateFilter by viewModel.coordinateFilter.collectAsStateWithLifecycle()
    val coordinateSearchRadius by viewModel.coordinateSearchRadius.collectAsStateWithLifecycle()
    val currentCoordinates by viewModel.currentCoordinates.collectAsStateWithLifecycle()
    val stampConfig by viewModel.stampConfig.collectAsStateWithLifecycle()
    val extended = LocalGeoLensColors.current
    val coroutineScope = rememberCoroutineScope()

    fun sharePhotos(photosToShare: List<GpsPhotoEntity>) {
        if (photosToShare.isEmpty()) return
        coroutineScope.launch {
            PhotoShareExportHelper.launchShareSheet(
                context = context,
                photos = photosToShare,
            ).onFailure {
                Toast.makeText(
                    context,
                    context.getString(R.string.detail_share_unavailable),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    var compactGrid by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }

    val isSelectionMode = selectedIds.isNotEmpty()

    BackHandler(enabled = isSelectionMode) {
        selectedIds = emptySet()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.importAndStampPhoto(uri)
        }
    }

    val geotaggedCount = remember(allPhotos) {
        allPhotos.count { it.latitude != null && it.longitude != null }
    }
    val surveyCount = remember(allPhotos) {
        allPhotos.count { it.surveyNumber.isNotBlank() }
    }
    val isCoordinateSorted = searchResult.activeCoordinateCenter != null
    val groupedPhotos = remember(filteredPhotos, isCoordinateSorted) {
        if (isCoordinateSorted && filteredPhotos.isNotEmpty()) {
            listOf(PhotoDateGroup(dateLabel = "Nearest Matches", photos = filteredPhotos))
        } else {
            groupPhotosByDate(filteredPhotos)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Header Bar (Normal vs Multi-Select Contextual Bar)
            if (isSelectionMode) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { selectedIds = emptySet() },
                                modifier = Modifier.testTag("gallery_selection_close_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel selection",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val visibleIds = filteredPhotos.map { it.id }.toSet()
                                    selectedIds = if (selectedIds.size == visibleIds.size) {
                                        emptySet()
                                    } else {
                                        visibleIds
                                    }
                                },
                                modifier = Modifier.testTag("gallery_select_all_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SelectAll,
                                    contentDescription = "Select all",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            IconButton(
                                onClick = {
                                    val selectedPhotos = allPhotos.filter { it.id in selectedIds }
                                    sharePhotos(selectedPhotos)
                                },
                                modifier = Modifier.testTag("gallery_batch_share_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.detail_share),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            IconButton(
                                onClick = { showBatchDeleteDialog = true },
                                modifier = Modifier.testTag("gallery_batch_delete_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.detail_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${stringResource(R.string.app_name)} – ${stringResource(R.string.app_subtitle)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.nav_gallery),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        val statsLine = buildString {
                            append("${allPhotos.size} PHOTOS  •  $geotaggedCount GPS")
                            if (surveyCount > 0) append("  •  $surveyCount SURVEY")
                        }
                        Text(
                            text = statsLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.gpsLock,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (allPhotos.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                IconButton(
                                    onClick = { compactGrid = !compactGrid },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("gallery_grid_density_toggle"),
                                ) {
                                    Icon(
                                        imageVector = if (compactGrid) {
                                            Icons.Rounded.GridView
                                        } else {
                                            Icons.Rounded.ViewModule
                                        },
                                        contentDescription = stringResource(R.string.gallery_grid_toggle_cd),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.testTag("gallery_import_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.cd_import_photo),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Import",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search & Location / Coordinate Filter Controls
            if (allPhotos.isNotEmpty()) {
                GalleryGeoSearchSection(
                    searchQuery = searchQuery,
                    searchScope = searchScope,
                    locationFacets = locationFacets,
                    selectedLocationFacet = selectedLocationFacet,
                    explicitCoordinateFilter = explicitCoordinateFilter,
                    activeCoordinateCenter = searchResult.activeCoordinateCenter,
                    coordinateSearchRadius = coordinateSearchRadius,
                    currentCoordinates = currentCoordinates,
                    matchedCount = filteredPhotos.size,
                    totalCount = allPhotos.size,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSearchScopeChange = viewModel::setSearchScope,
                    onToggleLocationFacet = viewModel::toggleLocationFacet,
                    onApplyCoordinateFilter = viewModel::setCoordinateFilter,
                    onRadiusChange = viewModel::setCoordinateSearchRadius,
                    onClearCoordinateFilter = viewModel::clearCoordinateFilter,
                    onClearAllFilters = viewModel::clearAllGalleryFilters,
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GalleryFilter.entries.forEach { filter ->
                        val count = when (filter) {
                            GalleryFilter.ALL -> allPhotos.size
                            GalleryFilter.GPS_TAGGED -> geotaggedCount
                            GalleryFilter.SURVEY_TAGGED -> surveyCount
                        }
                        val selected = activeFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setGalleryFilter(filter) },
                            label = {
                                Text(
                                    text = "${filter.label} ($count)",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier.testTag("gallery_filter_${filter.name.lowercase()}"),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }

            // Main Grid or Empty State
            if (allPhotos.isEmpty()) {
                EmptyGeoGalleryState(
                    onOpenCamera = onOpenCamera,
                    onImportPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else if (filteredPhotos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val noMatchMessage = when {
                            searchResult.activeCoordinateCenter != null -> {
                                val c = searchResult.activeCoordinateCenter!!
                                "No photos found within ${c.radius.label} of ${String.format(Locale.US, "%.4f, %.4f", c.latitude, c.longitude)}"
                            }
                            selectedLocationFacet != null -> {
                                "No photos match ${selectedLocationFacet!!.name}"
                            }
                            searchQuery.isNotBlank() -> {
                                "No captured photos match \"$searchQuery\""
                            }
                            else -> {
                                "No photos in ${activeFilter.label}"
                            }
                        }
                        Text(
                            text = noMatchMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        OutlinedButton(
                            onClick = { viewModel.clearAllGalleryFilters() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("gallery_clear_filters_button"),
                        ) {
                            Text("Reset Filters")
                        }
                    }
                }
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    val columns = if (compactGrid) {
                        when {
                            maxWidth >= 840.dp -> 5
                            maxWidth >= 600.dp -> 4
                            else -> 3
                        }
                    } else {
                        when {
                            maxWidth >= 840.dp -> 4
                            maxWidth >= 600.dp -> 3
                            else -> 2
                        }
                    }
                    val spacing = if (compactGrid) 8.dp else 12.dp

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 88.dp),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("gallery_photo_grid"),
                    ) {
                        groupedPhotos.forEach { group ->
                            item(
                                key = "date_header_${group.dateLabel}",
                                contentType = "date_header",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = group.dateLabel.uppercase(),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${group.photos.size} ${if (group.photos.size == 1) "photo" else "photos"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            }

                            items(
                                items = group.photos,
                                key = { it.id },
                                contentType = { "photo_tile" },
                            ) { photo ->
                                val isSelected = photo.id in selectedIds
                                val distanceText = searchResult.distancesByPhotoId[photo.id]?.let { meters ->
                                    GallerySearchEngine.formatDistance(meters, stampConfig.unitSystem)
                                }
                                GalleryPhotoTile(
                                    photo = photo,
                                    compact = compactGrid,
                                    selectionMode = isSelectionMode,
                                    isSelected = isSelected,
                                    distanceLabel = distanceText,
                                    onClick = {
                                        if (isSelectionMode) {
                                            selectedIds = if (isSelected) {
                                                selectedIds - photo.id
                                            } else {
                                                selectedIds + photo.id
                                            }
                                        } else {
                                            onOpenPhotoDetail(photo.id)
                                        }
                                    },
                                    onLongClick = {
                                        selectedIds = if (isSelected) {
                                            selectedIds - photo.id
                                        } else {
                                            selectedIds + photo.id
                                        }
                                    },
                                    onQuickShare = { sharePhotos(listOf(photo)) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Camera Capture FAB
        if (allPhotos.isNotEmpty() && !isSelectionMode) {
            FloatingActionButton(
                onClick = onOpenCamera,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("gallery_camera_fab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = stringResource(R.string.cd_shutter),
                )
            }
        }
    }

    if (showBatchDeleteDialog) {
        val count = selectedIds.size
        AlertDialog(
            onDismissRequest = { showBatchDeleteDialog = false },
            title = { Text(stringResource(R.string.gallery_delete_batch_title)) },
            text = {
                Text(
                    "Remove $count ${if (count == 1) "photo" else "photos"} from ${stringResource(R.string.app_name)} and your device gallery?",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = selectedIds
                        showBatchDeleteDialog = false
                        viewModel.deletePhotos(toDelete) {
                            selectedIds = emptySet()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("gallery_confirm_batch_delete"),
                ) {
                    Text(stringResource(R.string.detail_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun EmptyGeoGalleryState(
    onOpenCamera: () -> Unit,
    onImportPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val gpsTeal = LocalGeoLensColors.current.gpsLock
    val outline = MaterialTheme.colorScheme.outline

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.size(136.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    drawCircle(outline.copy(alpha = 0.25f), r * 0.95f, style = Stroke(1.2.dp.toPx()))
                    drawCircle(outline.copy(alpha = 0.4f), r * 0.68f, style = Stroke(1.2.dp.toPx()))
                    drawCircle(gpsTeal.copy(alpha = 0.28f), r * 0.42f, style = Stroke(1.5.dp.toPx()))
                    drawLine(
                        outline.copy(alpha = 0.35f),
                        Offset(center.x - r, center.y),
                        Offset(center.x + r, center.y),
                        1.dp.toPx(),
                    )
                    drawLine(
                        outline.copy(alpha = 0.35f),
                        Offset(center.x, center.y - r),
                        Offset(center.x, center.y + r),
                        1.dp.toPx(),
                    )
                    drawCircle(primary.copy(alpha = 0.16f), r * 0.30f)
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Text(
                text = stringResource(R.string.gallery_empty_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )

            Text(
                text = stringResource(R.string.gallery_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onOpenCamera,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("empty_open_camera_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Open GPS Camera", style = MaterialTheme.typography.labelLarge)
            }

            OutlinedButton(
                onClick = onImportPhoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("empty_import_photo_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.import_photo_action))
            }
        }
    }
}
