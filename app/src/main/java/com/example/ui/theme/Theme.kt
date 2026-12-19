package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val OpticaDarkColorScheme = darkColorScheme(
    primary = OpticalAmber,
    onPrimary = ObsidianBlack,
    primaryContainer = OpticalAmberSoft,
    onPrimaryContainer = OpticalAmber,
    secondary = LunarCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = LunarCyanSoft,
    onSecondaryContainer = LunarCyan,
    tertiary = LevelEmerald,
    onTertiary = ObsidianBlack,
    error = SignalRed,
    onError = CrispWhite,
    errorContainer = SignalRedSoft,
    onErrorContainer = SignalRed,
    background = ObsidianBlack,
    onBackground = CrispWhite,
    surface = CarbonSurface,
    onSurface = CrispWhite,
    surfaceVariant = GraphitePanel,
    onSurfaceVariant = SecondarySilver,
    outline = SlateBorder,
    outlineVariant = GlassPillActive
)

private val OpticaShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OpticaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OpticaDarkColorScheme,
        typography = OpticaTypography,
        shapes = OpticaShapes,
        content = content
    )
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    OpticaTheme(content = content)
}
