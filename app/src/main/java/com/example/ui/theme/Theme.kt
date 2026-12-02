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
    success = StatusSuccessLight,
    warning = StatusWarningLight,
    error = StatusErrorLight,
    neutral = StatusNeutralLight
)

val LocalWindroidColors = staticCompositionLocalOf { DarkSemanticColors }

private val WindroidDarkColorScheme = darkColorScheme(
    primary = FluentAzureBright,
    onPrimary = Color(0xFF041E36),
    primaryContainer = Color(0xFF0D3A66),
    onPrimaryContainer = Color(0xFFD6EEFF),
    secondary = FluentTealAccent,
    onSecondary = Color(0xFF042925),
    secondaryContainer = Color(0xFF0E3E39),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = FluentAzurePrimary,
    background = FluentMidnight,
    onBackground = FluentTextPrimaryDark,
    surface = FluentMicaDark,
    onSurface = FluentTextPrimaryDark,
    surfaceVariant = FluentAcrylicDark,
    onSurfaceVariant = FluentTextSecondaryDark,
    outline = FluentBorderDark,
    error = StatusErrorDark,
    onError = Color(0xFF3F0A0A),
    errorContainer = Color(0xFF4C161B),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val WindroidLightColorScheme = lightColorScheme(
    primary = FluentAzureDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8EBFF),
    onPrimaryContainer = Color(0xFF002447),
    secondary = FluentTealDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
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
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val WindroidShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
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
