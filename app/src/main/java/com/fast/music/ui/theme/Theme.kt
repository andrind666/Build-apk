package com.fast.music.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorElevatedHighest = androidx.compose.ui.graphics.Color(0xFF2B3042)
private val ColorOutlineSoft = androidx.compose.ui.graphics.Color(0xFF1E2230)

private val MusicFastDarkColorScheme = darkColorScheme(
    primary = PulseCoral,
    onPrimary = TextPrimary,
    primaryContainer = CoralContainer,
    onPrimaryContainer = CoralWarm,
    secondary = IceCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = IceCyan,
    tertiary = CoralWarm,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceElevated,
    surfaceContainerHighest = ColorElevatedHighest,
    outline = BorderSubtle,
    outlineVariant = ColorOutlineSoft,
    error = ErrorCoral,
    onError = ObsidianBg,
    errorContainer = ErrorContainerDark,
    onErrorContainer = ErrorCoral
)

val MusicFastShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MusicFastTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MusicFastDarkColorScheme,
        typography = MusicFastTypography,
        shapes = MusicFastShapes,
        content = content
    )
}
