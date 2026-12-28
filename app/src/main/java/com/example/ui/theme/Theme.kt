package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Immutable
data class FastPdfExtendedColors(
    val canvasBackdrop: Color,
    val selectionAccent: Color,
    val selectionContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val hairline: Color
)

val LocalFastPdfColors = staticCompositionLocalOf {
    FastPdfExtendedColors(
        canvasBackdrop = CanvasBackdropLight,
        selectionAccent = CobaltLight,
        selectionContainer = CobaltContainerLight,
        success = EmeraldLight,
        successContainer = EmeraldContainerLight,
        onSuccessContainer = OnEmeraldContainerLight,
        hairline = OutlineVariantLight
    )
}

private val LightColorScheme = lightColorScheme(
    primary = CrimsonLight,
    onPrimary = OnCrimsonLight,
    primaryContainer = CrimsonContainerLight,
    onPrimaryContainer = OnCrimsonContainerLight,
    secondary = CobaltLight,
    onSecondary = OnCobaltLight,
    secondaryContainer = CobaltContainerLight,
    onSecondaryContainer = OnCobaltContainerLight,
    tertiary = EmeraldLight,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainerLight,
    onTertiaryContainer = OnEmeraldContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight
)

private val DarkColorScheme = darkColorScheme(
    primary = CrimsonDark,
    onPrimary = OnCrimsonDark,
    primaryContainer = CrimsonContainerDark,
    onPrimaryContainer = OnCrimsonContainerDark,
    secondary = CobaltDark,
    onSecondary = OnCobaltDark,
    secondaryContainer = CobaltContainerDark,
    onSecondaryContainer = OnCobaltContainerDark,
    tertiary = EmeraldDark,
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = EmeraldContainerDark,
    onTertiaryContainer = OnEmeraldContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FastPdfTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (useDarkTheme) {
        FastPdfExtendedColors(
            canvasBackdrop = CanvasBackdropDark,
            selectionAccent = CobaltDark,
            selectionContainer = CobaltContainerDark,
            success = EmeraldDark,
            successContainer = EmeraldContainerDark,
            onSuccessContainer = OnEmeraldContainerDark,
            hairline = OutlineVariantDark
        )
    } else {
        FastPdfExtendedColors(
            canvasBackdrop = CanvasBackdropLight,
            selectionAccent = CobaltLight,
            selectionContainer = CobaltContainerLight,
            success = EmeraldLight,
            successContainer = EmeraldContainerLight,
            onSuccessContainer = OnEmeraldContainerLight,
            hairline = OutlineVariantLight
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !useDarkTheme
            insetsController.isAppearanceLightNavigationBars = !useDarkTheme
        }
    }

    CompositionLocalProvider(LocalFastPdfColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

object FastPdfThemeExtras {
    val colors: FastPdfExtendedColors
        @Composable get() = LocalFastPdfColors.current
}
