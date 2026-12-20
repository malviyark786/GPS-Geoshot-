package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.R
import com.example.data.GeoFormatters
import com.example.data.GpsPhotoEntity
import com.example.ui.theme.LocalGeoLensColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryPhotoTile(
    photo: GpsPhotoEntity,
    compact: Boolean,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    distanceLabel: String? = null,
    onQuickShare: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val extended = LocalGeoLensColors.current
    val cornerRadius = if (compact) 8.dp else 18.dp
    val targetPx = if (compact) 240 else 520

    val imageRequest = remember(photo.mediaUri, photo.id, targetPx) {
        ImageRequest.Builder(context)
            .data(photo.mediaUri)
            .size(targetPx, targetPx)
            .precision(Precision.INEXACT)
            .scale(Scale.FILL)
            .allowRgb565(true)
            .crossfade(160)
            .memoryCacheKey("gallery_thumb_${photo.id}_$targetPx")
            .diskCacheKey("gallery_thumb_${photo.id}_$targetPx")
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    var loadFailed by remember(photo.mediaUri, photo.id) { mutableStateOf(false) }

    val locationLabel = remember(photo.city, photo.region, photo.localityLine, photo.addressLine, photo.latitude, photo.longitude) {
        val cityRegion = listOf(photo.city.trim(), photo.region.trim())
            .filter { it.isNotEmpty() }
            .joinToString(", ")
        cityRegion
            .ifBlank { photo.localityLine }
            .ifBlank { photo.addressLine }
            .ifBlank { GeoFormatters.formatDecimalPair(photo.latitude, photo.longitude) }
    }
    val coordsLabel = remember(photo.latitude, photo.longitude) {
        if (photo.latitude != null && photo.longitude != null) {
            GeoFormatters.formatDecimalPair(photo.latitude, photo.longitude)
        } else {
            null
        }
    }
    val shortDateLabel = remember(photo.capturedAtMillis) {
        GeoFormatters.formatShortDate(photo.capturedAtMillis)
    }

    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(if (compact) 1f else 0.82f)
            .clip(RoundedCornerShape(cornerRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("photo_card_${photo.id}"),
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isSelected) 2.dp else if (compact) 0.5.dp else 1.dp,
            color = borderColor,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (loadFailed) {
                PhotoErrorPlaceholder(compact = compact)
            } else {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = stringResource(R.string.cd_photo_thumbnail),
                    contentScale = ContentScale.Crop,
                    onError = { loadFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Bottom gradient scrim for legible telemetry (expanded cards only)
            if (!compact) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(108.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.93f),
                                ),
                            ),
                        ),
                )
            }

            // Selection dim scrim
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                )
            }

            // Top-start GPS indicator (tiny clean dot in 5-column mode; pill in expanded mode)
            if (photo.latitude != null && photo.longitude != null) {
                if (compact) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .size(8.dp),
                        shape = CircleShape,
                        color = extended.gpsLock,
                        border = BorderStroke(1.dp, Color.Black.copy(alpha = 0.65f)),
                    ) {}
                } else {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = extended.hudScrim,
                        border = BorderStroke(
                            1.dp,
                            if (distanceLabel != null) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            } else {
                                extended.gpsLock.copy(alpha = 0.45f)
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = if (distanceLabel != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    extended.gpsLock
                                },
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = distanceLabel ?: "GPS",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (distanceLabel != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    extended.gpsLock
                                },
                            )
                        }
                    }
                }
            }

            // Top-end selection checkbox in selection mode, or 1-tap ShareSheet button in browse mode
            if (selectionMode) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(if (compact) 4.dp else 8.dp)
                        .size(if (compact) 20.dp else 26.dp),
                    shape = CircleShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        extended.hudScrim
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isSelected) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = if (isSelected) "Selected" else "Not selected",
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(if (compact) 15.dp else 20.dp),
                        )
                    }
                }
            } else if (!compact && onQuickShare != null) {
                IconButton(
                    onClick = onQuickShare,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                        .testTag("photo_quick_share_${photo.id}"),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = extended.hudScrim,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.detail_share),
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Bottom metadata overlay (shown on expanded cards; date headers label 5-column groups)
            if (!compact) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = locationLabel,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (coordsLabel != null) {
                        Text(
                            text = coordsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = shortDateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoErrorPlaceholder(compact: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.BrokenImage,
                contentDescription = stringResource(R.string.gallery_photo_unavailable),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (compact) 22.dp else 28.dp),
            )
            if (!compact) {
                Text(
                    text = stringResource(R.string.gallery_photo_unavailable),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
