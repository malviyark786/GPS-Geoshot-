package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material.icons.rounded.Tag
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.CoordinateFormat
import com.example.data.GeoFormatters
import com.example.service.PhotoShareExportHelper
import com.example.ui.components.CompassRoseDial
import com.example.ui.components.FullScreenZoomablePhotoOverlay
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
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val extended = LocalGeoLensColors.current
    val photoFlow = remember(photoId) { viewModel.observePhoto(photoId) }
    val photo by photoFlow.collectAsStateWithLifecycle(initialValue = null)
    val stampConfig by viewModel.stampConfig.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()

    var noteDraft by remember(photoId) { mutableStateOf("") }
    var noteInitialized by remember(photoId) { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showFullScreenPhoto by rememberSaveable(photoId, initialFullScreen) {
        mutableStateOf(initialFullScreen)
    }
    var openedFullScreenFromDetails by rememberSaveable(photoId) {
        mutableStateOf(false)
    }
    var loadingGraceElapsed by remember(photoId) { mutableStateOf(false) }

    LaunchedEffect(photoId) {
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

    if (showFullScreenPhoto) {
        FullScreenZoomablePhotoOverlay(
            photo = currentPhoto,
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
            modifier = modifier.fillMaxSize(),
        )
    } else {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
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

            Text(
                text = currentPhoto.displayName.removeSuffix(".jpg"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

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
            // Stamped Photo Preview — tap anywhere or tap the pill to open full-screen zoomable viewer
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable {
                        openedFullScreenFromDetails = true
                        showFullScreenPhoto = true
                    }
                    .testTag("detail_photo_preview_card"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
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
                    val previewRequest = remember(currentPhoto.id, currentPhoto.mediaUri) {
                        ImageRequest.Builder(context)
                            .data(currentPhoto.mediaUri)
                            .size(1440)
                            .precision(Precision.INEXACT)
                            .allowRgb565(true)
                            .crossfade(160)
                            .memoryCacheKey("detail_preview_${currentPhoto.id}")
                            .build()
                    }
                    AsyncImage(
                        model = previewRequest,
                        contentDescription = stringResource(R.string.cd_photo_thumbnail),
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                    onClick = {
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
                    },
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

                    if (currentPhoto.surveyNumber.isNotBlank()) {
                        TelemetryRow(
                            icon = Icons.Rounded.Tag,
                            label = stringResource(R.string.survey_number_label),
                            value = currentPhoto.surveyNumber,
                        )
                    }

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
                        val shareIntent = PhotoShareExportHelper.buildShareIntent(context, currentPhoto)
                        if (shareIntent != null) {
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(shareIntent, "Share Geo Photo"),
                                )
                            }
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.detail_share_unavailable),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }
        }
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
                        viewModel.deletePhoto(currentPhoto.id, onDeleted = onBack)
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
