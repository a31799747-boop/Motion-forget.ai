package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val MotionForgeDarkScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = Color(0xFFA8F7FF),
    secondary = NeonCoral,
    onSecondary = OnNeonCoral,
    secondaryContainer = NeonCoralContainer,
    onSecondaryContainer = Color(0xFFFFD9DF),
    tertiary = KineticMint,
    onTertiary = Color(0xFF002119),
    tertiaryContainer = KineticMintContainer,
    onTertiaryContainer = Color(0xFFB3FCE5),
    background = StudioObsidian,
    onBackground = InkPrimary,
    surface = StudioSurface,
    onSurface = InkPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHighest,
    outline = OutlineSubtle,
    outlineVariant = Color(0xFF1F273D),
    error = ErrorCrimson,
    onError = Color.White
)

private val MotionForgeLightScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB3EEFA),
    onPrimaryContainer = Color(0xFF001F25),
    secondary = LightSecondary,
    onSecondary = Color.White,
    tertiary = Color(0xFF0A7E62),
    background = LightSurface,
    onBackground = LightInk,
    surface = Color.White,
    onSurface = LightInk,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626)
)

val MotionForgeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MotionForgeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MotionForgeDarkScheme else MotionForgeLightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MotionForgeTypography,
        shapes = MotionForgeShapes,
        content = content
    )
}
