package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class GeoLensExtendedColors(
    val gpsLock: Color = GpsTeal,
    val gpsLockContainer: Color = GpsTealContainer,
    val signalAmber: Color = SignalAmber,
    val hudScrim: Color = Color(0xC4090C10),
    val hudBorder: Color = Color(0x38F0EEE8),
    val crosshair: Color = Color(0x66F5AD27),
)

val LocalGeoLensColors = staticCompositionLocalOf { GeoLensExtendedColors() }

private val GeoLensDarkColorScheme = darkColorScheme(
    primary = SignalAmber,
    onPrimary = SignalAmberDark,
    primaryContainer = SignalAmberContainer,
    onPrimaryContainer = SignalAmberLight,
    secondary = GpsTeal,
    onSecondary = GpsTealDark,
    secondaryContainer = GpsTealContainer,
    onSecondaryContainer = GpsTeal,
    tertiary = SignalAmberLight,
    onTertiary = SignalAmberDark,
    background = ObsidianBlack,
    onBackground = TerrainSand,
    surface = DeepSlate,
    onSurface = TerrainSand,
    surfaceVariant = SurfaceSlate,
    onSurfaceVariant = MutedSteel,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = DeepSlate,
    surfaceContainer = SurfaceSlate,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerHighest = Color(0xFF2A3542),
    outline = OutlineSlate,
    outlineVariant = Color(0xFF232D37),
    error = AlertCoral,
    onError = Color(0xFF2B0703),
    errorContainer = AlertCoralContainer,
    onErrorContainer = AlertCoral,
)

@Composable
fun GeoLensTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalGeoLensColors provides GeoLensExtendedColors()) {
        MaterialTheme(
            colorScheme = GeoLensDarkColorScheme,
            typography = GeoLensTypography,
            content = content,
        )
    }
}
