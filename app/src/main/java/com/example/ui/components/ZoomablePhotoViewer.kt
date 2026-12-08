package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.GeoFormatters
import com.example.data.GpsPhotoEntity
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.max

/**
 * Pure zoom & pan math helpers for full-screen photo viewing.
 * Extracted for deterministic unit testing.
 */
object PhotoZoomMath {
    const val MIN_PHOTO_ZOOM = 1f
    const val MAX_PHOTO_ZOOM = 5f
    const val DOUBLE_TAP_ZOOM = 2.5f
    const val ZOOM_STEP = 0.5f

    fun clampZoom(
        scale: Float,
        minZoom: Float = MIN_PHOTO_ZOOM,
        maxZoom: Float = MAX_PHOTO_ZOOM,
    ): Float {
        if (!scale.isFinite()) return minZoom
        val safeMax = max(minZoom, maxZoom)
        return scale.coerceIn(minZoom, safeMax)
    }

    fun stepZoomIn(
        currentZoom: Float,
        step: Float = ZOOM_STEP,
        maxZoom: Float = MAX_PHOTO_ZOOM,
    ): Float = clampZoom(currentZoom + step, MIN_PHOTO_ZOOM, maxZoom)

    fun stepZoomOut(
        currentZoom: Float,
        step: Float = ZOOM_STEP,
        minZoom: Float = MIN_PHOTO_ZOOM,
    ): Float = clampZoom(currentZoom - step, minZoom, MAX_PHOTO_ZOOM)

    fun toggleDoubleTapZoom(
        currentZoom: Float,
        targetZoom: Float = DOUBLE_TAP_ZOOM,
        minZoom: Float = MIN_PHOTO_ZOOM,
    ): Float {
        return if (currentZoom > minZoom + 0.15f) {
            minZoom
        } else {
            clampZoom(targetZoom, minZoom, MAX_PHOTO_ZOOM)
        }
    }

    fun clampPanOffset(
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        containerWidth: Float,
        containerHeight: Float,
    ): Pair<Float, Float> {
        if (!scale.isFinite() || scale <= 1.001f || containerWidth <= 0f || containerHeight <= 0f) {
            return 0f to 0f
        }
        val maxOffsetX = (containerWidth * (scale - 1f)) / 2f
        val maxOffsetY = (containerHeight * (scale - 1f)) / 2f
        val clampedX = if (offsetX.isFinite()) offsetX.coerceIn(-maxOffsetX, maxOffsetX) else 0f
        val clampedY = if (offsetY.isFinite()) offsetY.coerceIn(-maxOffsetY, maxOffsetY) else 0f
        return clampedX to clampedY
    }

    /**
     * Computes the next (scale, offsetX, offsetY) for a two-finger pinch/pan gesture so the
     * image zooms smoothly around the user's pinch centroid instead of jumping toward the center.
     */
    fun calculateFocalPinchTransform(
        currentScale: Float,
        currentOffsetX: Float,
        currentOffsetY: Float,
        zoomChange: Float,
        panX: Float,
        panY: Float,
        centroidX: Float,
        centroidY: Float,
        containerWidth: Float,
        containerHeight: Float,
    ): Triple<Float, Float, Float> {
        val safeCurrentScale = clampZoom(currentScale)
        val safeZoomChange = if (zoomChange.isFinite() && zoomChange > 0f) zoomChange else 1f
        val nextScale = clampZoom(safeCurrentScale * safeZoomChange)
        if (nextScale <= MIN_PHOTO_ZOOM + 0.001f) {
            return Triple(MIN_PHOTO_ZOOM, 0f, 0f)
        }

        val scaleRatio = nextScale / safeCurrentScale
        val focalX = if (containerWidth > 0f && centroidX.isFinite()) {
            centroidX - containerWidth / 2f
        } else {
            0f
        }
        val focalY = if (containerHeight > 0f && centroidY.isFinite()) {
            centroidY - containerHeight / 2f
        } else {
            0f
        }
        val safePanX = if (panX.isFinite()) panX else 0f
        val safePanY = if (panY.isFinite()) panY else 0f

        val rawOffsetX = currentOffsetX * scaleRatio + focalX * (1f - scaleRatio) + safePanX
        val rawOffsetY = currentOffsetY * scaleRatio + focalY * (1f - scaleRatio) + safePanY

        val (clampedX, clampedY) = clampPanOffset(
            offsetX = rawOffsetX,
            offsetY = rawOffsetY,
            scale = nextScale,
            containerWidth = containerWidth,
            containerHeight = containerHeight,
        )
        return Triple(nextScale, clampedX, clampedY)
    }

    fun formatZoomLabel(zoom: Float): String {
        val safe = if (zoom.isFinite()) zoom else 1f
        return String.format(Locale.US, "%.1fx", safe)
    }
}

/**
 * Full-screen immersive photo viewer supporting smooth two-finger pinch-to-zoom around the
 * focal centroid, single-finger pan when zoomed, double-tap zoom toggle, continuous slider,
 * and tactile +/- zoom buttons.
 */
@Composable
fun FullScreenZoomablePhotoOverlay(
    photo: GpsPhotoEntity,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onOpenDetails: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)

    var scale by remember(photo.id) { mutableFloatStateOf(PhotoZoomMath.MIN_PHOTO_ZOOM) }
    var offsetX by remember(photo.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(photo.id) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var showZoomBadge by remember(photo.id) { mutableStateOf(false) }
    var zoomBadgeTrigger by remember(photo.id) { mutableIntStateOf(0) }

    LaunchedEffect(zoomBadgeTrigger) {
        if (zoomBadgeTrigger > 0) {
            showZoomBadge = true
            delay(1100L)
            showZoomBadge = false
        }
    }

    fun updateZoom(
        newScale: Float,
        targetOffsetX: Float = offsetX,
        targetOffsetY: Float = offsetY,
        showBadge: Boolean = false,
    ) {
        val clampedScale = PhotoZoomMath.clampZoom(newScale)
        scale = clampedScale
        val (cx, cy) = PhotoZoomMath.clampPanOffset(
            offsetX = targetOffsetX,
            offsetY = targetOffsetY,
            scale = clampedScale,
            containerWidth = containerSize.width.toFloat(),
            containerHeight = containerSize.height.toFloat(),
        )
        offsetX = cx
        offsetY = cy
        if (showBadge) {
            zoomBadgeTrigger += 1
        }
    }

    val subtitle = remember(photo.city, photo.region, photo.capturedAtMillis) {
        val place = listOf(photo.city, photo.region).filter { it.isNotBlank() }.joinToString(", ")
        if (place.isNotBlank()) place else GeoFormatters.formatTimestamp(photo.capturedAtMillis)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("full_photo_viewer_root"),
    ) {
        // Unified conflict-free pinch / pan / double-tap canvas reading live Snapshot state directly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { size ->
                    containerSize = size
                    val (cx, cy) = PhotoZoomMath.clampPanOffset(
                        offsetX = offsetX,
                        offsetY = offsetY,
                        scale = scale,
                        containerWidth = size.width.toFloat(),
                        containerHeight = size.height.toFloat(),
                    )
                    offsetX = cx
                    offsetY = cy
                }
                .pointerInput(photo.id) {
                    var lastTapTimeMs = 0L
                    var lastTapPosition = Offset.Zero

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val touchSlop = viewConfiguration.touchSlop
                        val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
                        var hadMultiTouch = false
                        var didPan = false
                        var totalPan = Offset.Zero
                        var lastSinglePos = firstDown.position

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedChanges = event.changes.filter { it.pressed }
                            if (pressedChanges.isEmpty()) {
                                break
                            }

                            if (pressedChanges.size >= 2) {
                                hadMultiTouch = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val (nextScale, nextX, nextY) = PhotoZoomMath.calculateFocalPinchTransform(
                                        currentScale = scale,
                                        currentOffsetX = offsetX,
                                        currentOffsetY = offsetY,
                                        zoomChange = zoomChange,
                                        panX = panChange.x,
                                        panY = panChange.y,
                                        centroidX = if (centroid.isSpecified) centroid.x else containerSize.width / 2f,
                                        centroidY = if (centroid.isSpecified) centroid.y else containerSize.height / 2f,
                                        containerWidth = containerSize.width.toFloat(),
                                        containerHeight = containerSize.height.toFloat(),
                                    )
                                    updateZoom(nextScale, nextX, nextY, showBadge = true)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (!hadMultiTouch && pressedChanges.size == 1) {
                                val change = pressedChanges.first()
                                lastSinglePos = change.position
                                val delta = change.position - change.previousPosition
                                if (delta != Offset.Zero) {
                                    totalPan += delta
                                    if (!didPan && totalPan.getDistance() > touchSlop) {
                                        didPan = true
                                    }
                                    if (didPan && scale > 1.01f) {
                                        updateZoom(
                                            newScale = scale,
                                            targetOffsetX = offsetX + delta.x,
                                            targetOffsetY = offsetY + delta.y,
                                            showBadge = false,
                                        )
                                        change.consume()
                                    }
                                }
                            }
                        }

                        if (!hadMultiTouch && !didPan) {
                            val now = System.currentTimeMillis()
                            val isDoubleTap = (now - lastTapTimeMs) <= doubleTapTimeout &&
                                (lastSinglePos - lastTapPosition).getDistance() <= touchSlop * 4f
                            if (isDoubleTap) {
                                lastTapTimeMs = 0L
                                val nextScale = PhotoZoomMath.toggleDoubleTapZoom(scale)
                                if (nextScale <= PhotoZoomMath.MIN_PHOTO_ZOOM + 0.01f) {
                                    updateZoom(PhotoZoomMath.MIN_PHOTO_ZOOM, 0f, 0f, showBadge = true)
                                } else {
                                    val centerX = containerSize.width / 2f
                                    val centerY = containerSize.height / 2f
                                    val focusOffsetX = (centerX - lastSinglePos.x) * (nextScale - 1f)
                                    val focusOffsetY = (centerY - lastSinglePos.y) * (nextScale - 1f)
                                    updateZoom(nextScale, focusOffsetX, focusOffsetY, showBadge = true)
                                }
                            } else {
                                lastTapTimeMs = now
                                lastTapPosition = lastSinglePos
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val viewerContext = LocalContext.current
            val fullPhotoRequest = remember(photo.id, photo.mediaUri) {
                ImageRequest.Builder(viewerContext)
                    .data(photo.mediaUri)
                    .size(2560)
                    .precision(Precision.INEXACT)
                    .allowRgb565(true)
                    .memoryCacheKey("full_photo_${photo.id}")
                    .build()
            }
            AsyncImage(
                model = fullPhotoRequest,
                contentDescription = stringResource(R.string.cd_full_photo_preview),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY,
                    )
                    .testTag("full_photo_image"),
            )
        }

        // Floating live magnification HUD badge while pinching/double-tapping/adjusting zoom
        AnimatedVisibility(
            visible = showZoomBadge,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 74.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier.testTag("full_photo_zoom_badge"),
            ) {
                Text(
                    text = PhotoZoomMath.formatZoomLabel(scale),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // Top Bar (Back, Title/Location, Share, Export, Details)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.78f),
                            Color.Black.copy(alpha = 0.35f),
                            Color.Transparent,
                        ),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_photo_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = photo.displayName.removeSuffix(".jpg"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                ) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_photo_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.detail_share),
                            tint = Color.White,
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                ) {
                    IconButton(
                        onClick = onExport,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_photo_export_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.detail_export),
                            tint = Color.White,
                        )
                    }
                }

                if (onOpenDetails != null) {
                    Surface(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenDetails)
                            .testTag("full_photo_details_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = stringResource(R.string.full_photo_details_action),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.full_photo_details_action),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Bottom Zoom Control Deck (Zoom Out -, Continuous Slider, Zoom In +, Reset)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.55f),
                            Color.Black.copy(alpha = 0.85f),
                        ),
                    ),
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.68f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val canZoomOut = scale > PhotoZoomMath.MIN_PHOTO_ZOOM + 0.02f
                        val canZoomIn = scale < PhotoZoomMath.MAX_PHOTO_ZOOM - 0.02f

                        IconButton(
                            onClick = {
                                updateZoom(PhotoZoomMath.stepZoomOut(scale), showBadge = true)
                            },
                            enabled = canZoomOut,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_photo_zoom_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomOut,
                                contentDescription = stringResource(R.string.cd_zoom_out),
                                tint = if (canZoomOut) Color.White else Color.White.copy(alpha = 0.35f),
                            )
                        }

                        Slider(
                            value = scale,
                            onValueChange = { nextScale ->
                                updateZoom(nextScale, showBadge = true)
                            },
                            valueRange = PhotoZoomMath.MIN_PHOTO_ZOOM..PhotoZoomMath.MAX_PHOTO_ZOOM,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("full_photo_zoom_slider"),
                        )

                        IconButton(
                            onClick = {
                                updateZoom(PhotoZoomMath.stepZoomIn(scale), showBadge = true)
                            },
                            enabled = canZoomIn,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_photo_zoom_in_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = stringResource(R.string.cd_zoom_in),
                                tint = if (canZoomIn) Color.White else Color.White.copy(alpha = 0.35f),
                            )
                        }

                        Spacer(modifier = Modifier.width(2.dp))

                        Surface(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    updateZoom(PhotoZoomMath.MIN_PHOTO_ZOOM, 0f, 0f, showBadge = true)
                                }
                                .testTag("full_photo_zoom_reset_button"),
                            shape = CircleShape,
                            color = if (canZoomOut) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White.copy(alpha = 0.14f)
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (canZoomOut) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.cd_zoom_reset),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Text(
                                    text = PhotoZoomMath.formatZoomLabel(scale),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = if (canZoomOut) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        Color.White
                                    },
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.full_photo_zoom_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }
        }
    }
}
