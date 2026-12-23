package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DubStreamDarkColorScheme = darkColorScheme(
    primary = SignalCyan,
    onPrimary = SignalCyanDark,
    primaryContainer = SignalCyanContainer,
    onPrimaryContainer = IceWhite,
    secondary = BroadcastAmber,
    onSecondary = BroadcastAmberDark,
    secondaryContainer = BroadcastAmberContainer,
    onSecondaryContainer = BroadcastAmber,
    tertiary = SignalGreen,
    onTertiary = ObsidianVoid,
    tertiaryContainer = SignalGreenContainer,
    onTertiaryContainer = SignalGreen,
    error = LiveCrimson,
    onError = IceWhite,
    errorContainer = LiveCrimsonContainer,
    onErrorContainer = LiveCrimson,
    background = ObsidianVoid,
    onBackground = IceWhite,
    surface = ObsidianSurface,
    onSurface = IceWhite,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = MutedSteel,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianElevated,
    outline = ObsidianOutline,
    outlineVariant = ObsidianElevated
)

private val DubStreamLightColorScheme = lightColorScheme(
    primary = DaylightCyan,
    onPrimary = DaylightSurface,
    primaryContainer = DaylightVariant,
    onPrimaryContainer = DaylightInk,
    secondary = DaylightAmber,
    onSecondary = DaylightSurface,
    background = DaylightBg,
    onBackground = DaylightInk,
    surface = DaylightSurface,
    onSurface = DaylightInk,
    surfaceVariant = DaylightVariant,
    onSurfaceVariant = SoftSlate,
    error = LiveCrimson,
    onError = DaylightSurface
)

val DubStreamShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DubStreamTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DubStreamDarkColorScheme else DubStreamLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = DubStreamShapes,
        content = content
    )
}
