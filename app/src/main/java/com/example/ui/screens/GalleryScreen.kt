package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.GalleryDateEngine
import com.example.data.GeoFormatters
import com.example.data.GpsPhotoEntity
import com.example.data.PhotoDateGroup
import com.example.service.GisExportFormat
import com.example.service.GisTrackExporter
import com.example.service.PhotoShareExportHelper
import com.example.ui.components.GalleryPhotoTile
import com.example.ui.components.GisExportRequest
import com.example.ui.components.GisExportSheet
import com.example.ui.components.SponsoredNativeAdCard
import com.example.ui.theme.LocalGeoLensColors
import com.example.viewmodel.GeoLensViewModel
import kotlinx.coroutines.launch

internal fun groupPhotosByDate(
    photos: List<GpsPhotoEntity>,
    nowMillis: Long = System.currentTimeMillis(),
): List<PhotoDateGroup> = GalleryDateEngine.groupPhotosByDate(
    photos = photos,
    nowMillis = nowMillis,
)

@Composable
fun GalleryScreen(
    viewModel: GeoLensViewModel,
    onOpenPhotoDetail: (Long) -> Unit,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    val groupedPhotos by viewModel.dateGroupedPhotos.collectAsStateWithLifecycle()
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

    var compactGrid by rememberSaveable { mutableStateOf(true) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var gisExportTarget by remember { mutableStateOf<Pair<List<GpsPhotoEntity>, String?>?>(null) }
    var pendingGisSaveRequest by remember { mutableStateOf<GisExportRequest?>(null) }

    val isSelectionMode = selectedIds.isNotEmpty()

    LaunchedEffect(allPhotos) {
        if (selectedIds.isNotEmpty()) {
            val validIds = allPhotos.mapTo(HashSet(allPhotos.size)) { it.id }
            val pruned = selectedIds.intersect(validIds)
            if (pruned.size != selectedIds.size) {
                selectedIds = pruned
            }
        }
    }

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

    val saveKmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(GisExportFormat.KML.mimeType),
    ) { destUri ->
        val req = pendingGisSaveRequest
        pendingGisSaveRequest = null
        if (destUri != null && req != null) {
            viewModel.exportGisToUri(
                destinationUri = destUri,
                photos = req.photos,
                format = req.format,
                documentTitle = req.documentTitle,
                includeTrack = req.includeTrack,
            )
        }
    }

    val saveGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(GisExportFormat.GPX.mimeType),
    ) { destUri ->
        val req = pendingGisSaveRequest
        pendingGisSaveRequest = null
        if (destUri != null && req != null) {
            viewModel.exportGisToUri(
                destinationUri = destUri,
                photos = req.photos,
                format = req.format,
                documentTitle = req.documentTitle,
                includeTrack = req.includeTrack,
            )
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
                .padding(horizontal = if (compactGrid) 12.dp else 16.dp),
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
                                    val visibleIds = allPhotos.map { it.id }.toSet()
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
                                    gisExportTarget = selectedPhotos to "${selectedPhotos.size} Selected Photos"
                                },
                                modifier = Modifier.testTag("gallery_batch_gis_export_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Map,
                                    contentDescription = stringResource(R.string.cd_gallery_gis_export),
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
                val headerDate = remember { GeoFormatters.formatHeaderDate(System.currentTimeMillis()) }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Top metadata line: App name + Date on left, single-line photo count badge on right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = headerDate,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (allPhotos.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = extended.gpsLockContainer,
                                border = BorderStroke(0.75.dp, extended.gpsLock.copy(alpha = 0.35f)),
                                modifier = Modifier.testTag("gallery_photo_count_badge"),
                            ) {
                                Text(
                                    text = "${allPhotos.size} ${if (allPhotos.size == 1) "photo" else "photos"}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = extended.gpsLock,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    // Second line: Gallery title aligned horizontally with GIS export, Grid toggle, and Import actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.nav_gallery),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )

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
                                        onClick = {
                                            gisExportTarget = allPhotos to "All Gallery Locations"
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("gallery_gis_export_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Map,
                                            contentDescription = stringResource(R.string.cd_gallery_gis_export),
                                            tint = extended.gpsLock,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }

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
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("gallery_import_button"),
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
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Main Date-Grouped Photo Grid (latest photo first, no filters)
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
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    val columns = if (compactGrid) {
                        when {
                            maxWidth >= 840.dp -> 7
                            maxWidth >= 600.dp -> 6
                            else -> 5
                        }
                    } else {
                        when {
                            maxWidth >= 840.dp -> 4
                            maxWidth >= 600.dp -> 3
                            else -> 2
                        }
                    }
                    val spacing = if (compactGrid) 4.dp else 12.dp

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 88.dp),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("gallery_photo_grid"),
                    ) {
                        groupedPhotos.forEachIndexed { groupIndex, group ->
                            item(
                                key = "date_header_${group.dateKey}",
                                contentType = "date_header",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                DateGridSectionHeader(
                                    group = group,
                                    onExportDateGis = {
                                        gisExportTarget = group.photos to group.dateLabel
                                    },
                                )
                            }

                            items(
                                items = group.photos,
                                key = { it.id },
                                contentType = { "photo_tile" },
                            ) { photo ->
                                val isSelected = photo.id in selectedIds
                                GalleryPhotoTile(
                                    photo = photo,
                                    compact = compactGrid,
                                    selectionMode = isSelectionMode,
                                    isSelected = isSelected,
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

                            // Non-intrusive Sponsored Native Ad card placed cleanly after the first date group
                            // once the gallery has enough photos so fresh/light galleries stay clutter-free
                            if (groupIndex == 0 && !isSelectionMode && allPhotos.size >= 6) {
                                item(
                                    key = "gallery_sponsored_native_ad",
                                    contentType = "native_ad",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    SponsoredNativeAdCard()
                                }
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
    gisExportTarget?.let { (targetPhotos, scopeLabel) ->
        GisExportSheet(
            photos = targetPhotos,
            scopeLabel = scopeLabel,
            onDismiss = { gisExportTarget = null },
            onSaveToDevice = { request ->
                gisExportTarget = null
                pendingGisSaveRequest = request
                when (request.format) {
                    GisExportFormat.KML -> saveKmlLauncher.launch(request.fileName)
                    GisExportFormat.GPX -> saveGpxLauncher.launch(request.fileName)
                }
            },
            onShareToGisApp = { request ->
                gisExportTarget = null
                coroutineScope.launch {
                    GisTrackExporter.launchShareSheet(
                        context = context,
                        photos = request.photos,
                        format = request.format,
                        documentTitle = request.documentTitle,
                        fileName = request.fileName,
                        includeTrack = request.includeTrack,
                    ).onSuccess { count ->
                        viewModel.notifyGisShared(request.format, count)
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: "Unable to export GIS file",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
        )
    }
}

@Composable
private fun DateGridSectionHeader(
    group: PhotoDateGroup,
    onExportDateGis: () -> Unit,
) {
    val hasGpsPhotos = remember(group.photos) {
        group.photos.any { it.latitude != null && it.longitude != null }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp)
            .testTag("date_group_header_${group.dateKey}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = group.dateLabel,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${group.photos.size} ${if (group.photos.size == 1) "photo" else "photos"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (hasGpsPhotos) {
                Surface(
                    onClick = onExportDateGis,
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("date_group_gis_export_${group.dateKey}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Route,
                            contentDescription = stringResource(R.string.cd_date_group_gis_export),
                            tint = LocalGeoLensColors.current.gpsLock,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "KML/GPX",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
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
