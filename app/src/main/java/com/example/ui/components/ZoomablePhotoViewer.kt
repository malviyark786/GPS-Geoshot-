package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Map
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.R
import com.example.data.GeoFormatters
import com.example.data.GpsPhotoEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * Full-screen immersive photo viewer supporting horizontal swipe browsing across gallery photos,
 * tap-to-hide cinema chrome, spring-animated double-tap zoom, smooth two-finger focal pinch-to-zoom,
 * interactive thumbnail filmstrip scrubber, and quick Share / Maps / Export / Details / Delete actions.
 */
@Composable
fun FullScreenZoomablePhotoOverlay(
    photo: GpsPhotoEntity,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onOpenDetails: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    galleryPhotos: List<GpsPhotoEntity> = listOf(photo),
    onActivePhotoChanged: ((GpsPhotoEntity) -> Unit)? = null,
    onOpenMaps: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    BackHandler(onBack = onClose)

    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val effectivePhotos = remember(galleryPhotos, photo) {
        if (galleryPhotos.any { it.id == photo.id }) galleryPhotos else listOf(photo)
    }
    val initialIndex = remember(effectivePhotos, photo.id) {
        effectivePhotos.indexOfFirst { it.id == photo.id }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialIndex,
        pageCount = { effectivePhotos.size },
    )

    // Keep pager aligned if photo list shrinks (e.g. after delete) or external photoId changes
    LaunchedEffect(photo.id, effectivePhotos.size) {
        val targetIndex = effectivePhotos.indexOfFirst { it.id == photo.id }
        if (targetIndex >= 0 && targetIndex != pagerState.currentPage) {
            pagerState.scrollToPage(targetIndex)
        }
    }

    val activePhoto = effectivePhotos.getOrElse(pagerState.currentPage) { photo }
    LaunchedEffect(activePhoto.id) {
        onActivePhotoChanged?.invoke(activePhoto)
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var showZoomControls by remember { mutableStateOf(false) }

    val scaleAnim = remember(activePhoto.id) { Animatable(PhotoZoomMath.MIN_PHOTO_ZOOM) }
    var scale by remember(activePhoto.id) { mutableFloatStateOf(PhotoZoomMath.MIN_PHOTO_ZOOM) }
    var offsetX by remember(activePhoto.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(activePhoto.id) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var showZoomBadge by remember(activePhoto.id) { mutableStateOf(false) }
    var zoomBadgeTrigger by remember(activePhoto.id) { mutableIntStateOf(0) }

    LaunchedEffect(zoomBadgeTrigger) {
        if (zoomBadgeTrigger > 0) {
            showZoomBadge = true
            delay(1100L)
            showZoomBadge = false
        }
    }

    fun updateZoomImmediate(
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

    fun animateZoomTo(
        targetScale: Float,
        targetOffsetX: Float = 0f,
        targetOffsetY: Float = 0f,
    ) {
        val clampedTarget = PhotoZoomMath.clampZoom(targetScale)
        val (clampedEndX, clampedEndY) = PhotoZoomMath.clampPanOffset(
            offsetX = targetOffsetX,
            offsetY = targetOffsetY,
            scale = clampedTarget,
            containerWidth = containerSize.width.toFloat(),
            containerHeight = containerSize.height.toFloat(),
        )
        val startScale = scale
        val startX = offsetX
        val startY = offsetY
        zoomBadgeTrigger += 1
        coroutineScope.launch {
            scaleAnim.snapTo(0f)
            scaleAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) {
                val t = value
                scale = startScale + (clampedTarget - startScale) * t
                offsetX = startX + (clampedEndX - startX) * t
                offsetY = startY + (clampedEndY - startY) * t
            }
        }
    }

    val titleText = remember(activePhoto.city, activePhoto.region, activePhoto.addressLine, activePhoto.displayName) {
        val place = listOf(activePhoto.city, activePhoto.region)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        place.ifBlank {
            activePhoto.addressLine.ifBlank { activePhoto.displayName.removeSuffix(".jpg") }
        }
    }
    val subtitleText = remember(activePhoto.capturedAtMillis, activePhoto.latitude, activePhoto.longitude) {
        val time = GeoFormatters.formatShortDate(activePhoto.capturedAtMillis)
        if (activePhoto.latitude != null && activePhoto.longitude != null) {
            "$time  •  ${GeoFormatters.formatDecimalPair(activePhoto.latitude, activePhoto.longitude)}"
        } else {
            time
        }
    }

    val filmstripListState = rememberLazyListState()
    LaunchedEffect(pagerState.currentPage, effectivePhotos.size) {
        if (effectivePhotos.size > 1) {
            filmstripListState.animateScrollToItem(
                index = (pagerState.currentPage - 2).coerceAtLeast(0),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("full_photo_viewer_root"),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = scale <= 1.02f,
            beyondViewportPageCount = 1,
            pageSpacing = 12.dp,
            modifier = Modifier
                .fillMaxSize()
                .testTag("full_photo_pager"),
        ) { pageIndex ->
            val pagePhoto = effectivePhotos[pageIndex]
            val isCurrentPage = pageIndex == pagerState.currentPage
            val pageScale = if (isCurrentPage) scale else 1f
            val pageOffsetX = if (isCurrentPage) offsetX else 0f
            val pageOffsetY = if (isCurrentPage) offsetY else 0f

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { size ->
                        if (isCurrentPage) {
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
                    }
                    .pointerInput(pagePhoto.id, isCurrentPage) {
                        if (!isCurrentPage) return@pointerInput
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
                                        updateZoomImmediate(nextScale, nextX, nextY, showBadge = true)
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
                                            updateZoomImmediate(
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
                                        animateZoomTo(PhotoZoomMath.MIN_PHOTO_ZOOM, 0f, 0f)
                                    } else {
                                        val centerX = containerSize.width / 2f
                                        val centerY = containerSize.height / 2f
                                        val focusOffsetX = (centerX - lastSinglePos.x) * (nextScale - 1f)
                                        val focusOffsetY = (centerY - lastSinglePos.y) * (nextScale - 1f)
                                        animateZoomTo(nextScale, focusOffsetX, focusOffsetY)
                                    }
                                } else {
                                    lastTapTimeMs = now
                                    lastTapPosition = lastSinglePos
                                    val capturedTapTime = now
                                    coroutineScope.launch {
                                        delay(doubleTapTimeout + 25L)
                                        if (lastTapTimeMs == capturedTapTime) {
                                            chromeVisible = !chromeVisible
                                        }
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val viewerContext = LocalContext.current
                val fullPhotoRequest = remember(pagePhoto.id, pagePhoto.mediaUri) {
                    ImageRequest.Builder(viewerContext)
                        .data(pagePhoto.mediaUri)
                        .size(2560)
                        .precision(Precision.INEXACT)
                        .allowRgb565(true)
                        .crossfade(120)
                        .memoryCacheKey("full_photo_${pagePhoto.id}")
                        .build()
                }
                AsyncImage(
                    model = fullPhotoRequest,
                    contentDescription = stringResource(R.string.cd_full_photo_preview),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = pageScale,
                            scaleY = pageScale,
                            translationX = pageOffsetX,
                            translationY = pageOffsetY,
                        )
                        .testTag(if (isCurrentPage) "full_photo_image" else "full_photo_image_${pagePhoto.id}"),
                )
            }
        }

        // Floating live magnification HUD badge while pinching/double-tapping/adjusting zoom
        AnimatedVisibility(
            visible = showZoomBadge,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 74.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.76f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                modifier = Modifier.testTag("full_photo_zoom_badge"),
            ) {
                Text(
                    text = PhotoZoomMath.formatZoomLabel(scale),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // Top Bar (Back, Title/Location/Coords, Photo Index Counter, Details)
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.84f),
                                Color.Black.copy(alpha = 0.42f),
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ViewerGlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        testTag = "full_photo_back_button",
                        onClick = onClose,
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp),
                    ) {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitleText.isNotBlank()) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (effectivePhotos.size > 1) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                            modifier = Modifier.testTag("full_photo_counter_pill"),
                        ) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${effectivePhotos.size}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                            color = MaterialTheme.colorScheme.primary,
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
        }

        // Bottom Deck: Expandable Zoom Bar, Thumbnail Filmstrip, and Quick Action Bar
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.62f),
                                Color.Black.copy(alpha = 0.90f),
                            ),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Expandable Precision Zoom Slider Bar (auto-appears when zoomed or toggled)
                AnimatedVisibility(visible = showZoomControls || scale > 1.02f) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val canZoomOut = scale > PhotoZoomMath.MIN_PHOTO_ZOOM + 0.02f
                            val canZoomIn = scale < PhotoZoomMath.MAX_PHOTO_ZOOM - 0.02f

                            IconButton(
                                onClick = {
                                    animateZoomTo(PhotoZoomMath.stepZoomOut(scale), offsetX, offsetY)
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
                                    updateZoomImmediate(nextScale, showBadge = true)
                                },
                                valueRange = PhotoZoomMath.MIN_PHOTO_ZOOM..PhotoZoomMath.MAX_PHOTO_ZOOM,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("full_photo_zoom_slider"),
                            )

                            IconButton(
                                onClick = {
                                    animateZoomTo(PhotoZoomMath.stepZoomIn(scale), offsetX, offsetY)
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

                            Surface(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        animateZoomTo(PhotoZoomMath.MIN_PHOTO_ZOOM, 0f, 0f)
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
                                    modifier = Modifier.padding(horizontal = 10.dp),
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
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (canZoomOut) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            Color.White
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Interactive Filmstrip Scrubber when browsing multiple photos
                if (effectivePhotos.size > 1) {
                    val stripContext = LocalContext.current
                    LazyRow(
                        state = filmstripListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 560.dp)
                            .testTag("full_photo_filmstrip"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        itemsIndexed(
                            items = effectivePhotos,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            val isSelected = index == pagerState.currentPage
                            val thumbRequest = remember(item.id, item.mediaUri) {
                                ImageRequest.Builder(stripContext)
                                    .data(item.mediaUri)
                                    .size(128, 128)
                                    .precision(Precision.INEXACT)
                                    .scale(Scale.FILL)
                                    .allowRgb565(true)
                                    .memoryCacheKey("filmstrip_${item.id}")
                                    .build()
                            }
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 50.dp else 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.White.copy(alpha = 0.24f)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                    },
                            ) {
                                AsyncImage(
                                    model = thumbRequest,
                                    contentDescription = stringResource(R.string.cd_photo_thumbnail),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                // Sleek Quick Action Dock
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp),
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ViewerDockAction(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.detail_share),
                            testTag = "full_photo_share_button",
                            onClick = onShare,
                        )
                        ViewerDockAction(
                            icon = Icons.Rounded.Download,
                            label = stringResource(R.string.detail_export),
                            testTag = "full_photo_export_button",
                            onClick = onExport,
                        )
                        if (onOpenMaps != null && activePhoto.latitude != null && activePhoto.longitude != null) {
                            ViewerDockAction(
                                icon = Icons.Rounded.Map,
                                label = "Maps",
                                testTag = "full_photo_maps_button",
                                onClick = onOpenMaps,
                            )
                        }
                        ViewerDockAction(
                            icon = Icons.Rounded.ZoomIn,
                            label = PhotoZoomMath.formatZoomLabel(scale),
                            highlighted = showZoomControls || scale > 1.02f,
                            testTag = "full_photo_zoom_toggle_button",
                            onClick = { showZoomControls = !showZoomControls },
                        )
                        if (onDelete != null) {
                            ViewerDockAction(
                                icon = Icons.Rounded.DeleteOutline,
                                label = stringResource(R.string.detail_delete),
                                tint = MaterialTheme.colorScheme.error,
                                testTag = "full_photo_delete_button",
                                onClick = onDelete,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.56f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun ViewerDockAction(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    tint: Color = Color.White,
) {
    val activeTint = if (highlighted) MaterialTheme.colorScheme.primary else tint
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = activeTint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            ),
            color = activeTint.copy(alpha = 0.92f),
            maxLines = 1,
        )
    }
}
