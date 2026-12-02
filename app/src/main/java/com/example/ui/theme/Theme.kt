package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.domain.model.ThemeMode

@Immutable
data class WindroidSemanticColors(
    val isDark: Boolean,
    val cardBorder: Color,
    val cardSurface: Color,
    val cardElevated: Color,
    val glassRimTopLeft: Color,
    val glassRimBottomRight: Color,
    val glassSheenTop: Color,
    val glassSheenBottom: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val orbTertiary: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val neutral: Color
)

private val DarkSemanticColors = WindroidSemanticColors(
    isDark = true,
    cardBorder = FluentBorderDark,
    cardSurface = FluentAcrylicDark,
    cardElevated = FluentCardElevatedDark,
    glassRimTopLeft = Color(0x66FFFFFF),
    glassRimBottomRight = Color(0x1460CDFF),
    glassSheenTop = Color(0x1FFFFFFF),
    glassSheenBottom = Color(0x03FFFFFF),
    orbPrimary = Color(0x552563EB),
    orbSecondary = Color(0x4406B6D4),
    orbTertiary = Color(0x3D6366F1),
    success = StatusSuccessDark,
    warning = StatusWarningDark,
    error = StatusErrorDark,
    neutral = StatusNeutralDark
)

private val LightSemanticColors = WindroidSemanticColors(
    isDark = false,
    cardBorder = FluentBorderLight,
    cardSurface = FluentSurfaceLight,
    cardElevated = FluentCardElevatedLight,
    glassRimTopLeft = Color(0xE6FFFFFF),
    glassRimBottomRight = Color(0x400067C0),
    glassSheenTop = Color(0x73FFFFFF),
    glassSheenBottom = Color(0x14FFFFFF),
    orbPrimary = Color(0x4D60A5FA),
    orbSecondary = Color(0x402DD4BF),
    orbTertiary = Color(0x33818CF8),
    success = StatusSuccessLight,
    warning = StatusWarningLight,
    error = StatusErrorLight,
    neutral = StatusNeutralLight
)

val LocalWindroidColors = staticCompositionLocalOf { DarkSemanticColors }

private val WindroidDarkColorScheme = darkColorScheme(
    primary = FluentAzureBright,
    onPrimary = Color(0xFF041E36),
    primaryContainer = Color(0x8A0D3A66),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = FluentTealAccent,
    onSecondary = Color(0xFF042925),
    secondaryContainer = Color(0x800E3E39),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = FluentVioletAccent,
    background = FluentMidnight,
    onBackground = FluentTextPrimaryDark,
    surface = FluentMicaDark,
    onSurface = FluentTextPrimaryDark,
    surfaceVariant = FluentAcrylicDark,
    onSurfaceVariant = FluentTextSecondaryDark,
    outline = FluentBorderDark,
    error = StatusErrorDark,
    onError = Color(0xFF3F0A0A),
    errorContainer = Color(0x8A4C161B),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val WindroidLightColorScheme = lightColorScheme(
    primary = FluentAzureDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xBFD8EBFF),
    onPrimaryContainer = Color(0xFF002447),
    secondary = FluentTealDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xBFCCFBF1),
    onSecondaryContainer = Color(0xFF093A35),
    tertiary = FluentAzurePrimary,
    background = FluentMicaLight,
    onBackground = FluentTextPrimaryLight,
    surface = FluentSurfaceLight,
    onSurface = FluentTextPrimaryLight,
    surfaceVariant = FluentCardElevatedLight,
    onSurfaceVariant = FluentTextSecondaryLight,
    outline = FluentBorderLight,
    error = StatusErrorLight,
    onError = Color.White,
    errorContainer = Color(0xD9FEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val WindroidShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun WindroidTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDarkTheme) WindroidDarkColorScheme else WindroidLightColorScheme
    val semanticColors = if (useDarkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalWindroidColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = WindroidTypography,
            shapes = WindroidShapes,
            content = content
        )
    }
}
