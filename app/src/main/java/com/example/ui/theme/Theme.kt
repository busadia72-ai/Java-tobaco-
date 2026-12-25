package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ScarsDarkColorScheme = darkColorScheme(
    primary = ScarAmber,
    onPrimary = StudioChassis,
    primaryContainer = ScarAmberDim,
    onPrimaryContainer = BoneWhite,
    secondary = MistCyan,
    onSecondary = StudioChassis,
    secondaryContainer = MistCyanDim,
    onSecondaryContainer = BoneWhite,
    tertiary = CrimsonScar,
    onTertiary = BoneWhite,
    tertiaryContainer = CrimsonScarDim,
    onTertiaryContainer = BoneWhite,
    background = StudioChassis,
    onBackground = BoneWhite,
    surface = StudioDeck,
    onSurface = BoneWhite,
    surfaceVariant = StudioDeckElevated,
    onSurfaceVariant = SlateText,
    surfaceContainerLowest = StudioWell,
    surfaceContainerLow = StudioDeck,
    surfaceContainer = StudioDeckElevated,
    surfaceContainerHigh = ColorHex(0xFF232833),
    surfaceContainerHighest = ColorHex(0xFF2B313E),
    outline = StudioBezel,
    outlineVariant = StudioBezelBright
)

private fun ColorHex(value: Long) = androidx.compose.ui.graphics.Color(value)

private val ScarsShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ScarsSynthTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ScarsDarkColorScheme,
        typography = AppTypography,
        shapes = ScarsShapes,
        content = content
    )
}
