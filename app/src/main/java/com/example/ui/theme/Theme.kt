package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ColorContainerPurple = Color(0xFF2D1B69)
private val ColorContainerBlue = Color(0xFF172554)

private val HindiDubDarkScheme = darkColorScheme(
    primary = ElectricViolet,
    onPrimary = TextPrimary,
    primaryContainer = ColorContainerPurple,
    onPrimaryContainer = TextPrimary,
    secondary = ElectricBlue,
    onSecondary = TextPrimary,
    secondaryContainer = ColorContainerBlue,
    onSecondaryContainer = TextPrimary,
    tertiary = CyanPulse,
    onTertiary = StudioObsidian,
    background = StudioObsidian,
    onBackground = TextPrimary,
    surface = StudioDeepNavy,
    onSurface = TextPrimary,
    surfaceVariant = StudioCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = StudioDeepNavy,
    surfaceContainer = StudioCard,
    surfaceContainerHigh = StudioCardElevated,
    outline = StudioOutline,
    outlineVariant = StudioOutlineStrong,
    error = StatusError,
    onError = TextPrimary,
)

private val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun HindiDubTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = HindiDubDarkScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content,
    )
}
