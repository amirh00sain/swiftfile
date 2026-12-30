package com.swiftfile.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Material 3 (Material You) tonal fallback palettes.
// On Android 12+ (API 31+) the real wallpaper-derived dynamic colors are used.
// ---------------------------------------------------------------------------

private val LightColors: ColorScheme = lightColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFF2F5DA8),
    onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFD6E3FF),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF001B3F),
    secondary = androidx.compose.ui.graphics.Color(0xFF555F71),
    onSecondary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFD9E3F8),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF121C2B),
    tertiary = androidx.compose.ui.graphics.Color(0xFF6B5778),
    onTertiary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFFF3D9FC),
    onTertiaryContainer = androidx.compose.ui.graphics.Color(0xFF25132F),
    error = androidx.compose.ui.graphics.Color(0xFFBA1A1A),
    onError = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    errorContainer = androidx.compose.ui.graphics.Color(0xFFFFDAD6),
    onErrorContainer = androidx.compose.ui.graphics.Color(0xFF410002),
    background = androidx.compose.ui.graphics.Color(0xFFF9F9FF),
    onBackground = androidx.compose.ui.graphics.Color(0xFF191C20),
    surface = androidx.compose.ui.graphics.Color(0xFFF9F9FF),
    onSurface = androidx.compose.ui.graphics.Color(0xFF191C20),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE0E2EC),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF44474F),
    outline = androidx.compose.ui.graphics.Color(0xFF74777F),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFFC4C6D0),
    inverseSurface = androidx.compose.ui.graphics.Color(0xFF2E3036),
    inverseOnSurface = androidx.compose.ui.graphics.Color(0xFFF0F0F7),
    inversePrimary = androidx.compose.ui.graphics.Color(0xFFABC7FF),
    surfaceDim = androidx.compose.ui.graphics.Color(0xFFD9D9E0),
    surfaceBright = androidx.compose.ui.graphics.Color(0xFFF9F9FF),
    surfaceContainerLowest = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFFF3F3FA),
    surfaceContainer = androidx.compose.ui.graphics.Color(0xFFEDEDF4),
    surfaceContainerHigh = androidx.compose.ui.graphics.Color(0xFFE7E8EE),
    surfaceContainerHighest = androidx.compose.ui.graphics.Color(0xFFE1E2E9),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFABC7FF),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF002F62),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF13468C),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFD6E3FF),
    secondary = androidx.compose.ui.graphics.Color(0xFFBDC7DC),
    onSecondary = androidx.compose.ui.graphics.Color(0xFF273141),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF3E4758),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFD9E3F8),
    tertiary = androidx.compose.ui.graphics.Color(0xFFD8B9E4),
    onTertiary = androidx.compose.ui.graphics.Color(0xFF3C2948),
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFF543F61),
    onTertiaryContainer = androidx.compose.ui.graphics.Color(0xFFF3D9FC),
    error = androidx.compose.ui.graphics.Color(0xFFFFB4AB),
    onError = androidx.compose.ui.graphics.Color(0xFF690005),
    errorContainer = androidx.compose.ui.graphics.Color(0xFF93000A),
    onErrorContainer = androidx.compose.ui.graphics.Color(0xFFFFDAD6),
    background = androidx.compose.ui.graphics.Color(0xFF111318),
    onBackground = androidx.compose.ui.graphics.Color(0xFFE2E2E9),
    surface = androidx.compose.ui.graphics.Color(0xFF111318),
    onSurface = androidx.compose.ui.graphics.Color(0xFFE2E2E9),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF44474F),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFC4C6D0),
    outline = androidx.compose.ui.graphics.Color(0xFF8E9099),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF44474F),
    inverseSurface = androidx.compose.ui.graphics.Color(0xFFE2E2E9),
    inverseOnSurface = androidx.compose.ui.graphics.Color(0xFF2E3036),
    inversePrimary = androidx.compose.ui.graphics.Color(0xFF2F5DA8),
    surfaceDim = androidx.compose.ui.graphics.Color(0xFF111318),
    surfaceBright = androidx.compose.ui.graphics.Color(0xFF37393F),
    surfaceContainerLowest = androidx.compose.ui.graphics.Color(0xFF0C0E13),
    surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFF191C20),
    surfaceContainer = androidx.compose.ui.graphics.Color(0xFF1D2024),
    surfaceContainerHigh = androidx.compose.ui.graphics.Color(0xFF282A2F),
    surfaceContainerHighest = androidx.compose.ui.graphics.Color(0xFF33353A),
)

// ---------------------------------------------------------------------------
// Material 3 type scale (titleLarge, titleMedium, bodyMedium, labelLarge, ...)
// ---------------------------------------------------------------------------

private fun style(
    size: Int,
    lineHeight: Int,
    weight: FontWeight,
    letterSpacing: Double = 0.0,
) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing.sp,
)

val SwiftFileTypography = Typography(
    headlineMedium = style(28, 36, FontWeight.SemiBold),
    headlineSmall = style(24, 32, FontWeight.SemiBold),
    titleLarge = style(22, 28, FontWeight.SemiBold),
    titleMedium = style(16, 24, FontWeight.SemiBold, 0.15),
    titleSmall = style(14, 20, FontWeight.Medium, 0.1),
    bodyLarge = style(16, 24, FontWeight.Normal, 0.5),
    bodyMedium = style(14, 20, FontWeight.Normal, 0.25),
    bodySmall = style(12, 16, FontWeight.Normal, 0.4),
    labelLarge = style(14, 20, FontWeight.Medium, 0.1),
    labelMedium = style(12, 16, FontWeight.Medium, 0.5),
    labelSmall = style(11, 16, FontWeight.Medium, 0.5),
)

// ---------------------------------------------------------------------------
// Material 3 shape scale: extraSmall → extraLarge
// ---------------------------------------------------------------------------

val SwiftFileShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * SwiftFile Material 3 theme.
 *
 * @param darkTheme `null` follows the system; `true`/`false` forces dark/light.
 * @param dynamicColor use Android 12+ Material You wallpaper colors when available.
 */
@Composable
fun SwiftFileTheme(
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = darkTheme ?: isSystemInDarkTheme()
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SwiftFileTypography,
        shapes = SwiftFileShapes,
        content = content,
    )
}
