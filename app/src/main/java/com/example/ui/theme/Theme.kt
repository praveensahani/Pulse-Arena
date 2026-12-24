package com.example.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PulseDarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = VoidObsidian,
    primaryContainer = NeonCyanDim,
    onPrimaryContainer = IceWhite,
    secondary = PlasmaMagenta,
    onSecondary = IceWhite,
    secondaryContainer = PlasmaMagentaDim,
    onSecondaryContainer = IceWhite,
    tertiary = IonAmber,
    onTertiary = VoidObsidian,
    background = VoidObsidian,
    onBackground = IceWhite,
    surface = HullSlate,
    onSurface = IceWhite,
    surfaceVariant = PanelSurface,
    onSurfaceVariant = SilverMist,
    surfaceContainerLowest = VoidObsidian,
    surfaceContainerLow = DeepSpace,
    surfaceContainer = HullSlate,
    surfaceContainerHigh = PanelSurface,
    surfaceContainerHighest = PanelElevated,
    outline = OutlineSlate,
    outlineVariant = OutlineCyanSubtle,
    error = AlertRed,
    onError = VoidObsidian
)

private val PulseShapes = Shapes(
    extraSmall = CutCornerShape(4.dp),
    small = CutCornerShape(8.dp),
    medium = CutCornerShape(12.dp),
    large = CutCornerShape(16.dp),
    extraLarge = CutCornerShape(20.dp)
)

@Composable
fun PulseArenaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PulseDarkColorScheme,
        typography = PulseTypography,
        shapes = PulseShapes,
        content = content
    )
}
