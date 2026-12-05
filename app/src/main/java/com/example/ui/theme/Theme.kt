package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NovaDarkColorScheme = darkColorScheme(
    primary = NovaPrimary,
    onPrimary = Color.White,
    primaryContainer = NovaPrimaryDeep,
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = NovaSecondary,
    onSecondary = Color(0xFF041E2B),
    secondaryContainer = Color(0xFF0C354D),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = NovaTertiary,
    onTertiary = Color(0xFF1F0A38),
    background = NovaBackground,
    onBackground = NovaTextPrimary,
    surface = NovaSurface,
    onSurface = NovaTextPrimary,
    surfaceVariant = NovaSurfaceElevated,
    onSurfaceVariant = NovaTextSecondary,
    surfaceContainerLow = NovaSurface,
    surfaceContainer = NovaSurfaceElevated,
    surfaceContainerHigh = Color(0xFF202840),
    outline = NovaOutline,
    outlineVariant = Color(0xFF1C2236),
    error = NovaError,
    onError = Color(0xFF2B070B),
    errorContainer = NovaErrorContainer,
    onErrorContainer = Color(0xFFFECACA)
)

private val NovaLightColorScheme = lightColorScheme(
    primary = NovaPrimaryDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF9333EA),
    onTertiary = Color.White,
    background = NovaLightBackground,
    onBackground = NovaLightTextPrimary,
    surface = NovaLightSurface,
    onSurface = NovaLightTextPrimary,
    surfaceVariant = NovaLightSurfaceElevated,
    onSurfaceVariant = NovaLightTextSecondary,
    surfaceContainerLow = NovaLightSurface,
    surfaceContainer = NovaLightSurfaceElevated,
    surfaceContainerHigh = Color(0xFFE2E6F3),
    outline = NovaLightOutline,
    outlineVariant = Color(0xFFE2E8F0),
    error = NovaLightError,
    onError = Color.White,
    errorContainer = NovaLightErrorContainer,
    onErrorContainer = Color(0xFF7F1D1D)
)

val NovaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NovaTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NovaDarkColorScheme else NovaLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NovaTypography,
        shapes = NovaShapes,
        content = content
    )
}
