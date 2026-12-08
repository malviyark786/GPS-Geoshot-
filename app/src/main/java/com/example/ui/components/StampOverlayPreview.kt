package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FormattedStampOverlay
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.StampOverlayFormatter
import com.example.data.StampStyle
import com.example.ui.theme.LocalGeoLensColors

private val PhotoOverlayShadow = Shadow(
    color = Color.Black.copy(alpha = 0.88f),
    offset = Offset(0f, 1.5f),
    blurRadius = 6f,
)

private val OverlayBgFieldCard = Color.Black.copy(alpha = 0.58f)
private val OverlayBgSurveyStrip = Color.Black.copy(alpha = 0.62f)
private val OverlayBgMinimalHud = Color.Black.copy(alpha = 0.54f)

@Composable
fun LiveStampOverlay(
    telemetry: GpsTelemetry,
    config: StampConfig,
    modifier: Modifier = Modifier,
) {
    val lines = remember(telemetry, config) {
        StampOverlayFormatter.format(telemetry, config)
    }
    when (config.style) {
        StampStyle.FIELD_CARD -> FieldCardStamp(telemetry, config, lines, modifier)
        StampStyle.SURVEY_STRIP -> SurveyStripStamp(config, lines, modifier)
        StampStyle.MINIMAL_HUD -> MinimalHudStamp(config, lines, modifier)
        StampStyle.EXPEDITION_BADGE -> ExpeditionBadgeStamp(config, lines, modifier)
    }
}

@Composable
private fun FieldCardStamp(
    telemetry: GpsTelemetry,
    config: StampConfig,
    lines: FormattedStampOverlay,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val coords = lines.coordsText
    val locationLine1 = lines.addressLine1
    val locationLine2 = lines.addressLine2
    val surveyText = lines.surveyText
    val revenueText = lines.revenueText
    val metrics = lines.metricsLine

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(OverlayBgFieldCard)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (config.showCustomTag && config.customTag.isNotBlank()) {
                    Text(
                        text = config.customTag.uppercase(),
                        style = MaterialTheme.typography.labelLarge.copy(shadow = PhotoOverlayShadow),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (surveyText.isNotBlank()) {
                    Text(
                        text = surveyText,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            shadow = PhotoOverlayShadow,
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (revenueText.isNotBlank()) {
                    Text(
                        text = revenueText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            shadow = PhotoOverlayShadow,
                        ),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.96f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (config.showCoordinates) {
                    Text(
                        text = coords,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            shadow = PhotoOverlayShadow,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (locationLine1.isNotBlank()) {
                    Text(
                        text = locationLine1,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            shadow = PhotoOverlayShadow,
                        ),
                        color = Color.White.copy(alpha = 0.95f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (locationLine2.isNotBlank()) {
                    Text(
                        text = locationLine2,
                        style = MaterialTheme.typography.bodySmall.copy(shadow = PhotoOverlayShadow),
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (metrics.isNotBlank()) {
                    Text(
                        text = metrics,
                        style = MaterialTheme.typography.labelSmall.copy(shadow = PhotoOverlayShadow),
                        color = extended.gpsLock,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (lines.timestampText.isNotBlank()) {
                    TimestampOverlayRow(
                        text = lines.timestampText,
                        suffix = "GPS GEOSHOT",
                    )
                }
            }

            if (config.showCompass) {
                CompassRoseDial(
                    headingDegrees = telemetry.headingDegrees,
                    size = 46.dp,
                )
            }
        }
    }
}

@Composable
private fun SurveyStripStamp(
    config: StampConfig,
    lines: FormattedStampOverlay,
    modifier: Modifier = Modifier,
) {
    val coords = lines.coordsText
    val locationLine1 = lines.addressLine1
    val locationLine2 = lines.addressLine2
    val surveyText = lines.surveyText
    val revenueText = lines.revenueText
    val metrics = lines.metricsLine

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(OverlayBgSurveyStrip)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val header = if (config.showCustomTag && config.customTag.isNotBlank()) {
            "GPS GEOSHOT SURVEY  •  ${config.customTag.uppercase()}"
        } else {
            "GPS GEOSHOT  –  CAPTURE. LOCATE. VERIFY."
        }
        Text(
            text = header,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                shadow = PhotoOverlayShadow,
            ),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val combinedSurvey = listOf(surveyText, revenueText)
            .filter { it.isNotBlank() }
            .joinToString("  •  ")
        if (combinedSurvey.isNotBlank()) {
            Text(
                text = combinedSurvey,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = PhotoOverlayShadow,
                ),
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (config.showCoordinates) {
            Text(
                text = coords,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = PhotoOverlayShadow,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val fullLocation = listOf(locationLine1, locationLine2)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        if (fullLocation.isNotBlank()) {
            Text(
                text = fullLocation,
                style = MaterialTheme.typography.bodySmall.copy(shadow = PhotoOverlayShadow),
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (metrics.isNotBlank()) {
            Text(
                text = metrics,
                style = MaterialTheme.typography.labelSmall.copy(shadow = PhotoOverlayShadow),
                color = LocalGeoLensColors.current.gpsLock,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (lines.timestampText.isNotBlank()) {
            TimestampOverlayRow(text = lines.timestampText)
        }
    }
}

@Composable
private fun MinimalHudStamp(
    config: StampConfig,
    lines: FormattedStampOverlay,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val coords = lines.coordsText
    val locationLine1 = lines.addressLine1
    val locationLine2 = lines.addressLine2
    val surveyText = lines.surveyText
    val revenueText = lines.revenueText
    val metrics = lines.metricsLine

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(OverlayBgMinimalHud)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (config.showCustomTag && config.customTag.isNotBlank()) {
            Text(
                text = config.customTag.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = PhotoOverlayShadow,
                ),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (surveyText.isNotBlank()) {
            Text(
                text = surveyText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = PhotoOverlayShadow,
                ),
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (revenueText.isNotBlank()) {
            Text(
                text = revenueText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    shadow = PhotoOverlayShadow,
                ),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (config.showCoordinates) {
            Text(
                text = coords,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                    fontWeight = FontWeight.Bold,
                    shadow = PhotoOverlayShadow,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (locationLine1.isNotBlank()) {
            Text(
                text = locationLine1,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    shadow = PhotoOverlayShadow,
                ),
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (locationLine2.isNotBlank()) {
            Text(
                text = locationLine2,
                style = MaterialTheme.typography.bodySmall.copy(shadow = PhotoOverlayShadow),
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (metrics.isNotBlank()) {
            Text(
                text = metrics,
                style = MaterialTheme.typography.labelSmall.copy(shadow = PhotoOverlayShadow),
                color = extended.gpsLock,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (lines.timestampText.isNotBlank()) {
            TimestampOverlayRow(text = lines.timestampText)
        }
    }
}

@Composable
private fun ExpeditionBadgeStamp(
    config: StampConfig,
    lines: FormattedStampOverlay,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val coords = lines.coordsText
    val locationLine1 = lines.addressLine1
    val locationLine2 = lines.addressLine2
    val surveyText = lines.surveyText
    val revenueText = lines.revenueText
    val metrics = lines.metricsLine

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(OverlayBgFieldCard)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val badgeTitle = if (config.showCustomTag && config.customTag.isNotBlank()) {
            "▲  ${config.customTag.uppercase()}"
        } else {
            "▲  GPS GEOSHOT EXPEDITION"
        }
        Text(
            text = badgeTitle,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                shadow = PhotoOverlayShadow,
            ),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (surveyText.isNotBlank()) {
            Text(
                text = surveyText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = PhotoOverlayShadow,
                ),
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (revenueText.isNotBlank()) {
            Text(
                text = revenueText,
                style = MaterialTheme.typography.labelSmall.copy(shadow = PhotoOverlayShadow),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (config.showCoordinates) {
            Text(
                text = coords,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = PhotoOverlayShadow,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val fullLocation = listOf(locationLine1, locationLine2)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        if (fullLocation.isNotBlank()) {
            Text(
                text = fullLocation,
                style = MaterialTheme.typography.bodySmall.copy(shadow = PhotoOverlayShadow),
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (metrics.isNotBlank()) {
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = metrics,
                style = MaterialTheme.typography.labelSmall.copy(shadow = PhotoOverlayShadow),
                color = extended.gpsLock,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (lines.timestampText.isNotBlank()) {
            TimestampOverlayRow(text = lines.timestampText)
        }
    }
}

@Composable
private fun TimestampOverlayRow(
    text: String,
    suffix: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = if (suffix.isNullOrBlank()) text else "$text  •  $suffix",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                shadow = PhotoOverlayShadow,
            ),
            color = Color.White.copy(alpha = 0.97f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
