package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.ads.AdManager
import com.example.ads.GeoShotPremiumManager
import com.example.data.CoordinateFormat
import com.example.data.GeoFormatters
import com.example.service.GisExportFormat
import com.example.service.GisTrackExporter
import com.example.service.PhotoShareExportHelper
import com.example.ui.components.CompassRoseDial
import com.example.ui.components.FullScreenZoomablePhotoOverlay
import com.example.ui.components.GisExportRequest
import com.example.ui.components.GisExportSheet
import com.example.ui.components.RewardedOfferDialog
import com.example.ui.theme.LocalGeoLensColors
import com.example.viewmodel.GeoLensViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoDetailScreen(
    photoId: Long,
    viewModel: GeoLensViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialFullScreen: Boolean = false,
    onFullScreenChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val extended = LocalGeoLensColors.current
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    var activePhotoId by rememberSaveable(photoId) { mutableStateOf(photoId) }
    val photoFlow = remember(activePhotoId) { viewModel.observePhoto(activePhotoId) }
    val photo by photoFlow.collectAsStateWithLifecycle(initialValue = null)
    val stampConfig by viewModel.stampConfig.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val entitlements by GeoShotPremiumManager.entitlements.collectAsStateWithLifecycle()

    var noteDraft by remember(activePhotoId) { mutableStateOf("") }
    var noteInitialized by remember(activePhotoId) { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showGisExportSheet by remember { mutableStateOf(false) }
    var pendingGisSaveRequest by remember { mutableStateOf<GisExportRequest?>(null) }
    var showRewardedExportDialog by remember { mutableStateOf(false) }
    var showFullScreenPhoto by rememberSaveable(photoId, initialFullScreen) {
        mutableStateOf(initialFullScreen)
    }
    LaunchedEffect(showFullScreenPhoto) {
        onFullScreenChanged(showFullScreenPhoto)
    }
    var openedFullScreenFromDetails by rememberSaveable(photoId) {
        mutableStateOf(false)
    }
    var loadingGraceElapsed by remember(activePhotoId) { mutableStateOf(false) }

    LaunchedEffect(activePhotoId) {
        loadingGraceElapsed = false
        delay(450L)
        loadingGraceElapsed = true
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg"),
    ) { destinationUri ->
        val activePhoto = photo
        if (destinationUri != null && activePhoto != null) {
            viewModel.exportPhotoToUri(activePhoto, destinationUri)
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

    LaunchedEffect(photo?.note) {
        val current = photo
        if (current != null && !noteInitialized) {
            noteDraft = current.note
            noteInitialized = true
        }
    }

    val currentPhoto = photo
    if (currentPhoto == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(if (initialFullScreen) Color.Black else MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            if (!loadingGraceElapsed) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Photo not found",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (initialFullScreen) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(onClick = onBack) {
                        Text("Go Back")
                    }
                }
            }
        }
        return
    }

    val hasCoords = currentPhoto.latitude != null && currentPhoto.longitude != null
    val decimalText = remember(currentPhoto.latitude, currentPhoto.longitude) {
        GeoFormatters.formatDecimalPair(currentPhoto.latitude, currentPhoto.longitude)
    }
    val dmsText = remember(currentPhoto.latitude, currentPhoto.longitude) {
        GeoFormatters.formatCoordinates(
            currentPhoto.latitude,
            currentPhoto.longitude,
            CoordinateFormat.DMS,
        )
    }
    val fullAddress = remember(currentPhoto.addressLine, currentPhoto.localityLine) {
        listOf(currentPhoto.addressLine, currentPhoto.localityLine)
            .filter { it.isNotBlank() }
            .joinToString(", ")
    }

    fun launchShare() {
        coroutineScope.launch {
            PhotoShareExportHelper.launchShareSheet(
                context = context,
                photos = listOf(currentPhoto),
            ).onFailure {
                Toast.makeText(
                    context,
                    context.getString(R.string.detail_share_unavailable),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun openInMaps() {
        val lat = currentPhoto.latitude
        val lng = currentPhoto.longitude
        if (lat != null && lng != null) {
            val label = Uri.encode(fullAddress.ifBlank { currentPhoto.displayName })
            val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($label)")
            val intent = Intent(Intent.ACTION_VIEW, geoUri)
            runCatching { context.startActivity(intent) }
                .onFailure {
                    Toast.makeText(
                        context,
                        context.getString(R.string.no_maps_app),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
        }
    }

    val effectivePhotos = remember(allPhotos, currentPhoto) {
        if (allPhotos.any { it.id == currentPhoto.id }) allPhotos else listOf(currentPhoto)
    }
    val currentIndex = remember(effectivePhotos, currentPhoto.id) {
        effectivePhotos.indexOfFirst { it.id == currentPhoto.id }.coerceAtLeast(0)
    }
    val hasMultiplePhotos = effectivePhotos.size > 1
    val canPrev = currentIndex > 0
    val canNext = currentIndex in 0 until effectivePhotos.lastIndex

    if (showFullScreenPhoto) {
        FullScreenZoomablePhotoOverlay(
            photo = currentPhoto,
            galleryPhotos = effectivePhotos,
            onActivePhotoChanged = { swipedPhoto ->
                if (swipedPhoto.id != activePhotoId) {
                    activePhotoId = swipedPhoto.id
                }
            },
            onClose = {
                if (openedFullScreenFromDetails || !initialFullScreen) {
                    openedFullScreenFromDetails = false
                    showFullScreenPhoto = false
                } else {
                    onBack()
                }
            },
            onShare = { launchShare() },
            onExport = { showExportSheet = true },
            onOpenDetails = {
                openedFullScreenFromDetails = false
                showFullScreenPhoto = false
            },
            onOpenMaps = { openInMaps() },
            onDelete = { showDeleteDialog = true },
            modifier = modifier.fillMaxSize(),
        )
    } else {
    val detailPagerState = rememberPagerState(
        initialPage = currentIndex,
        pageCount = { effectivePhotos.size },
    )
    LaunchedEffect(detailPagerState.currentPage, effectivePhotos) {
        val pagedPhoto = effectivePhotos.getOrNull(detailPagerState.currentPage)
        if (pagedPhoto != null && pagedPhoto.id != activePhotoId) {
            activePhotoId = pagedPhoto.id
        }
    }
    LaunchedEffect(activePhotoId, effectivePhotos) {
        val targetIdx = effectivePhotos.indexOfFirst { it.id == activePhotoId }
        if (targetIdx >= 0 && targetIdx != detailPagerState.currentPage) {
            detailPagerState.scrollToPage(targetIdx)
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top Action Bar with Prev / Counter / Next quick review controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("detail_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }

            if (hasMultiplePhotos) {
                IconButton(
                    onClick = {
                        if (canPrev) {
                            coroutineScope.launch {
                                detailPagerState.animateScrollToPage(currentIndex - 1)
                            }
                        }
                    },
                    enabled = canPrev,
                    modifier = Modifier.testTag("detail_prev_photo_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_detail_prev_photo),
                        tint = if (canPrev) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = currentPhoto.displayName.removeSuffix(".jpg"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasMultiplePhotos) {
                    Text(
                        text = "${currentIndex + 1} / ${effectivePhotos.size}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("detail_photo_counter"),
                    )
                }
            }

            if (hasMultiplePhotos) {
                IconButton(
                    onClick = {
                        if (canNext) {
                            coroutineScope.launch {
                                detailPagerState.animateScrollToPage(currentIndex + 1)
                            }
                        }
                    },
                    enabled = canNext,
                    modifier = Modifier.testTag("detail_next_photo_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.cd_detail_next_photo),
                        tint = if (canNext) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                    )
                }
            }

            IconButton(
                onClick = { showDeleteDialog = true },
                modifier = Modifier.testTag("detail_delete_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.detail_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Swipeable Stamped Photo Preview — swipe left/right between photos, tap or pinch for full-screen zoom
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .testTag("detail_photo_preview_card"),
                shape = RoundedCornerShape(22.dp),
                color = Color.Black,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .pointerInput(currentPhoto.id) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        event.changes.forEach { it.consume() }
                                        openedFullScreenFromDetails = true
                                        showFullScreenPhoto = true
                                        break
                                    }
                                    if (pressedCount == 0) break
                                }
                            }
                        },
                ) {
                    HorizontalPager(
                        state = detailPagerState,
                        beyondViewportPageCount = 1,
                        pageSpacing = 12.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("detail_photo_pager"),
                    ) { pageIndex ->
                        val pagePhoto = effectivePhotos[pageIndex]
                        val previewRequest = remember(pagePhoto.id, pagePhoto.mediaUri) {
                            ImageRequest.Builder(context)
                                .data(pagePhoto.mediaUri)
                                .size(1440)
                                .precision(Precision.INEXACT)
                                .allowRgb565(true)
                                .crossfade(140)
                                .memoryCacheKey("detail_preview_${pagePhoto.id}")
                                .build()
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable {
                                    openedFullScreenFromDetails = true
                                    showFullScreenPhoto = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = previewRequest,
                                contentDescription = stringResource(R.string.cd_photo_thumbnail),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .clip(CircleShape)
                            .clickable {
                                openedFullScreenFromDetails = true
                                showFullScreenPhoto = true
                            }
                            .testTag("detail_open_fullscreen_button"),
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = stringResource(R.string.detail_open_full_photo),
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.detail_open_full_photo),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            // Primary Actions Row: Share & Export (Save to Device / External Apps)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { launchShare() },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_share_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.detail_share),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                FilledTonalButton(
                    onClick = { showExportSheet = true },
                    enabled = !isExporting,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_export_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.detail_export),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            // Secondary Actions Row: Open in Maps & Copy Coords
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { openInMaps() },
                    enabled = hasCoords,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_open_maps_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Map,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.detail_open_maps),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                OutlinedButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("GPS Coordinates", decimalText))
                        Toast.makeText(
                            context,
                            context.getString(R.string.copied_to_clipboard),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    enabled = hasCoords,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_copy_coords_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.detail_copy_coords),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            // Telemetry Console Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "GPS TELEMETRY",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (hasCoords) decimalText else "No GPS Fix Recorded",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (hasCoords) {
                                Text(
                                    text = dmsText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.gpsLock,
                                )
                            }
                        }

                        CompassRoseDial(
                            headingDegrees = currentPhoto.headingDegrees,
                            size = 56.dp,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (fullAddress.isNotBlank()) {
                        TelemetryRow(
                            icon = Icons.Rounded.LocationOn,
                            label = "Location",
                            value = fullAddress,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TelemetryMiniStat(
                            icon = Icons.Rounded.Height,
                            label = "ALTITUDE",
                            value = GeoFormatters.formatAltitude(
                                currentPhoto.altitudeMeters,
                                stampConfig.unitSystem,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryMiniStat(
                            icon = Icons.Rounded.Explore,
                            label = "HEADING",
                            value = GeoFormatters.formatCompass(currentPhoto.headingDegrees),
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryMiniStat(
                            icon = Icons.Rounded.MyLocation,
                            label = "ACCURACY",
                            value = GeoFormatters.formatAccuracy(
                                currentPhoto.accuracyMeters,
                                stampConfig.unitSystem,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    TelemetryRow(
                        icon = Icons.Rounded.Schedule,
                        label = "Captured",
                        value = GeoFormatters.formatTimestamp(
                            currentPhoto.capturedAtMillis,
                            stampConfig.timestampFormat,
                        ),
                    )
                }
            }

            // Editable Field Note Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.detail_note_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_note_input"),
                        placeholder = {
                            Text(stringResource(R.string.detail_note_placeholder))
                        },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    )
                    val isDirty = noteDraft.trim() != currentPhoto.note.trim()
                    Button(
                        onClick = { viewModel.savePhotoNote(currentPhoto.id, noteDraft) },
                        enabled = isDirty,
                        modifier = Modifier
                            .align(Alignment.End)
                            .height(44.dp)
                            .testTag("detail_save_note_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.detail_save_note))
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    }

    if (showExportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.testTag("detail_export_sheet"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.detail_export_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                ExportOptionCard(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = stringResource(R.string.detail_export_save_gallery),
                    subtitle = stringResource(R.string.detail_export_save_gallery_desc),
                    testTag = "export_save_gallery_option",
                    onClick = {
                        showExportSheet = false
                        viewModel.exportPhotoToDevice(currentPhoto)
                    },
                )

                ExportOptionCard(
                    icon = Icons.Rounded.FolderOpen,
                    title = stringResource(R.string.detail_export_save_as),
                    subtitle = stringResource(R.string.detail_export_save_as_desc),
                    testTag = "export_save_as_option",
                    onClick = {
                        showExportSheet = false
                        createDocumentLauncher.launch(
                            PhotoShareExportHelper.buildExportFileName(currentPhoto),
                        )
                    },
                )

                ExportOptionCard(
                    icon = Icons.Rounded.Share,
                    title = stringResource(R.string.detail_export_share_external),
                    subtitle = stringResource(R.string.detail_export_share_external_desc),
                    testTag = "export_share_external_option",
                    onClick = {
                        showExportSheet = false
                        launchShare()
                    },
                )

                if (hasCoords) {
                    ExportOptionCard(
                        icon = Icons.Rounded.Map,
                        title = stringResource(R.string.detail_export_gis),
                        subtitle = stringResource(R.string.detail_export_gis_desc),
                        testTag = "export_gis_option",
                        onClick = {
                            showExportSheet = false
                            showGisExportSheet = true
                        },
                    )
                }

                val bonusUnlocked = entitlements.hasBonusExportAccess()
                ExportOptionCard(
                    icon = Icons.Rounded.WorkspacePremium,
                    title = stringResource(R.string.detail_export_bonus_report),
                    subtitle = stringResource(
                        if (bonusUnlocked) {
                            R.string.detail_export_bonus_report_desc_unlocked
                        } else {
                            R.string.detail_export_bonus_report_desc_locked
                        },
                    ),
                    testTag = "export_bonus_report_option",
                    onClick = {
                        showExportSheet = false
                        if (bonusUnlocked) {
                            GeoShotPremiumManager.consumeBonusExportCreditIfNeeded(context)
                            PhotoShareExportHelper.shareVerificationReport(context, currentPhoto)
                        } else {
                            showRewardedExportDialog = true
                        }
                    },
                )
            }
        }
    }

    if (showGisExportSheet) {
        GisExportSheet(
            photos = listOf(currentPhoto),
            scopeLabel = fullAddress.ifBlank { currentPhoto.displayName.removeSuffix(".jpg") },
            onDismiss = { showGisExportSheet = false },
            onSaveToDevice = { request ->
                showGisExportSheet = false
                pendingGisSaveRequest = request
                when (request.format) {
                    GisExportFormat.KML -> saveKmlLauncher.launch(request.fileName)
                    GisExportFormat.GPX -> saveGpxLauncher.launch(request.fileName)
                }
            },
            onShareToGisApp = { request ->
                showGisExportSheet = false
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

    if (showRewardedExportDialog) {
        RewardedOfferDialog(
            title = stringResource(R.string.rewarded_export_title),
            rewardDescription = stringResource(R.string.rewarded_export_desc),
            onWatchAd = {
                showRewardedExportDialog = false
                val hostActivity = generateSequence(context) { ctx ->
                    (ctx as? ContextWrapper)?.baseContext
                }.filterIsInstance<Activity>().firstOrNull()
                AdManager.showRewardedAd(
                    activity = hostActivity,
                    onRewardEarned = {
                        GeoShotPremiumManager.grantRewardedBonusExportUnlock(context)
                        Toast.makeText(
                            context,
                            "Bonus GPS Verification Report unlocked for 24 hours!",
                            Toast.LENGTH_SHORT,
                        ).show()
                        PhotoShareExportHelper.shareVerificationReport(context, currentPhoto)
                    },
                    onUnavailable = { reason ->
                        Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                    },
                    onDismissedWithoutReward = {
                        Toast.makeText(
                            context,
                            "Video closed early — watch to the end to unlock the bonus report.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            },
            onDismiss = { showRewardedExportDialog = false },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.detail_delete_title)) },
            text = { Text(stringResource(R.string.detail_delete_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        val remaining = allPhotos.filterNot { it.id == currentPhoto.id }
                        if (remaining.isNotEmpty()) {
                            val currentIdx = allPhotos.indexOfFirst { it.id == currentPhoto.id }.coerceAtLeast(0)
                            val nextPhoto = remaining[currentIdx.coerceAtMost(remaining.lastIndex)]
                            viewModel.deletePhoto(currentPhoto.id) {
                                activePhotoId = nextPhoto.id
                            }
                        } else {
                            viewModel.deletePhoto(currentPhoto.id, onDeleted = onBack)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("detail_confirm_delete_button"),
                ) {
                    Text(stringResource(R.string.detail_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun ExportOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TelemetryRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun TelemetryMiniStat(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LocalGeoLensColors.current.gpsLock,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
