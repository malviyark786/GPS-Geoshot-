package com.example.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGeoLensColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Computes the horizon roll deviation in degrees relative to the nearest cardinal (0/90/180/270)
 * orientation from raw gravity/accelerometer (gx, gy, gz) vectors.
 * Returns null when the phone is held nearly flat (pointing straight up/down) so the level hides cleanly.
 */
object HorizonLevelMath {
    fun computeTiltDeviationDegrees(gx: Float, gy: Float, gz: Float): Float? {
        val planarMag = kotlin.math.hypot(gx.toDouble(), gy.toDouble()).toFloat()
        val totalMag = kotlin.math.hypot(planarMag.toDouble(), gz.toDouble()).toFloat()
        if (totalMag < 1f || planarMag < totalMag * 0.35f) {
            return null // Device is nearly flat (overhead / tabletop shot)
        }
        val rawAngleDeg = Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat()
        // Nearest cardinal (0, ±90, ±180)
        val nearestCardinal = (kotlin.math.round(rawAngleDeg / 90f) * 90f)
        var diff = rawAngleDeg - nearestCardinal
        while (diff > 180f) diff -= 360f
        while (diff < -180f) diff += 360f
        return diff.coerceIn(-45f, 45f)
    }

    fun isWithinLevelThreshold(tiltDegrees: Float?, thresholdDegrees: Float = 1.6f): Boolean {
        return tiltDegrees != null && abs(tiltDegrees) <= thresholdDegrees
    }
}

/**
 * Optional 3x3 Rule-of-Thirds camera framing grid with dual-contrast strokes (legible against
 * both bright skies and dark interiors), subtle rule-of-thirds intersection ticks, and an optional
 * live spirit/horizon alignment level that snaps to emerald-teal when straight.
 */
@Composable
fun CameraGridOverlay(
    visible: Boolean,
    showHorizonLevel: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val extended = LocalGeoLensColors.current
    val primaryColor = MaterialTheme.colorScheme.primary

    var rawTiltDegrees by remember { mutableStateOf<Float?>(null) }
    var smoothedTilt by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, visible, showHorizonLevel) {
        if (!visible || !showHorizonLevel) {
            rawTiltDegrees = null
            onDispose {}
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

            if (sensor == null) {
                rawTiltDegrees = null
                onDispose {}
            } else {
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val tilt = HorizonLevelMath.computeTiltDeviationDegrees(
                            gx = event.values[0],
                            gy = event.values[1],
                            gz = event.values[2],
                        )
                        if (tilt == null) {
                            rawTiltDegrees = null
                        } else {
                            // Low-pass filter for buttery-smooth 60fps needle movement
                            smoothedTilt = if (rawTiltDegrees == null) {
                                tilt
                            } else {
                                smoothedTilt + (tilt - smoothedTilt) * 0.22f
                            }
                            rawTiltDegrees = smoothedTilt
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                sensorManager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                onDispose {
                    sensorManager?.unregisterListener(listener)
                }
            }
        }
    }

    val isLevel = HorizonLevelMath.isWithinLevelThreshold(rawTiltDegrees)
    val animatedTilt by animateFloatAsState(
        targetValue = rawTiltDegrees ?: 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "horizon_tilt_angle",
    )
    val levelColor by animateColorAsState(
        targetValue = if (isLevel) extended.gpsLock else Color.White.copy(alpha = 0.88f),
        animationSpec = tween(180),
        label = "horizon_level_color",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(180)),
        modifier = modifier
            .fillMaxSize()
            .testTag("camera_3x3_grid_overlay"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val thirdW = w / 3f
            val thirdH = h / 3f

            val shadowStroke = 2.2.dp.toPx()
            val lineStroke = 1.dp.toPx()
            val shadowColor = Color.Black.copy(alpha = 0.34f)
            val lineColor = Color.White.copy(alpha = 0.44f)

            // Vertical 3x3 grid lines (x = 1/3, 2/3) with dual-contrast backing
            val vLines = floatArrayOf(thirdW, thirdW * 2f)
            vLines.forEach { x ->
                drawLine(shadowColor, Offset(x, 0f), Offset(x, h), shadowStroke)
                drawLine(lineColor, Offset(x, 0f), Offset(x, h), lineStroke)
            }

            // Horizontal 3x3 grid lines (y = 1/3, 2/3) with dual-contrast backing
            val hLines = floatArrayOf(thirdH, thirdH * 2f)
            hLines.forEach { y ->
                drawLine(shadowColor, Offset(0f, y), Offset(w, y), shadowStroke)
                drawLine(lineColor, Offset(0f, y), Offset(w, y), lineStroke)
            }

            // Delicate power-point intersection accents at the 4 rule-of-thirds intersections
            val tickLen = 7.dp.toPx()
            val tickStroke = 1.6.dp.toPx()
            val accentTickColor = primaryColor.copy(alpha = 0.72f)
            for (x in vLines) {
                for (y in hLines) {
                    drawLine(
                        color = shadowColor,
                        start = Offset(x - tickLen, y),
                        end = Offset(x + tickLen, y),
                        strokeWidth = tickStroke + 1.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = shadowColor,
                        start = Offset(x, y - tickLen),
                        end = Offset(x, y + tickLen),
                        strokeWidth = tickStroke + 1.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = accentTickColor,
                        start = Offset(x - tickLen, y),
                        end = Offset(x + tickLen, y),
                        strokeWidth = tickStroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = accentTickColor,
                        start = Offset(x, y - tickLen),
                        end = Offset(x, y + tickLen),
                        strokeWidth = tickStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }

            val cx = w / 2f
            val cy = h / 2f

            // Live Horizon Alignment Level bar when sensor reports non-flat orientation
            if (showHorizonLevel && rawTiltDegrees != null) {
                val referenceSpan = 42.dp.toPx()
                val centerGap = 14.dp.toPx()
                val refColor = Color.White.copy(alpha = 0.42f)

                // Stationary outer reference ticks (left & right of horizon bar)
                drawLine(
                    color = shadowColor,
                    start = Offset(cx - referenceSpan - 12.dp.toPx(), cy),
                    end = Offset(cx - referenceSpan, cy),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = refColor,
                    start = Offset(cx - referenceSpan - 12.dp.toPx(), cy),
                    end = Offset(cx - referenceSpan, cy),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = shadowColor,
                    start = Offset(cx + referenceSpan, cy),
                    end = Offset(cx + referenceSpan + 12.dp.toPx(), cy),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = refColor,
                    start = Offset(cx + referenceSpan, cy),
                    end = Offset(cx + referenceSpan + 12.dp.toPx(), cy),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )

                // Rotating horizon bar around the center
                val rad = Math.toRadians((-animatedTilt).toDouble())
                val dx = cos(rad).toFloat()
                val dy = sin(rad).toFloat()
                val barHalf = 34.dp.toPx()
                val startPt = Offset(cx - dx * barHalf, cy - dy * barHalf)
                val endPt = Offset(cx + dx * barHalf, cy + dy * barHalf)

                drawLine(
                    color = Color.Black.copy(alpha = 0.45f),
                    start = startPt,
                    end = endPt,
                    strokeWidth = 3.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = levelColor,
                    start = startPt,
                    end = endPt,
                    strokeWidth = if (isLevel) 2.4.dp.toPx() else 1.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )

                // Small crisp center alignment dot
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f),
                    radius = if (isLevel) 4.dp.toPx() else 3.dp.toPx(),
                    center = Offset(cx, cy),
                )
                drawCircle(
                    color = levelColor,
                    radius = if (isLevel) 2.8.dp.toPx() else 2.dp.toPx(),
                    center = Offset(cx, cy),
                )
            } else {
                // Classic crisp center alignment reticle when flat or level disabled
                val reticleSize = 12.dp.toPx()
                val gap = 4.dp.toPx()
                val reticleColor = primaryColor.copy(alpha = 0.72f)
                val reticleStroke = 1.5.dp.toPx()
                drawLine(reticleColor, Offset(cx - reticleSize, cy), Offset(cx - gap, cy), reticleStroke, StrokeCap.Round)
                drawLine(reticleColor, Offset(cx + gap, cy), Offset(cx + reticleSize, cy), reticleStroke, StrokeCap.Round)
                drawLine(reticleColor, Offset(cx, cy - reticleSize), Offset(cx, cy - gap), reticleStroke, StrokeCap.Round)
                drawLine(reticleColor, Offset(cx, cy + gap), Offset(cx, cy + reticleSize), reticleStroke, StrokeCap.Round)
            }
        }
    }
}
