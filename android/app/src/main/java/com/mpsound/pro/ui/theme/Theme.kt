package com.mpsound.pro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object StudioColors {
    val Background = Color(0xFF07090F)
    val Surface = Color(0xFF0E1422)
    val SurfaceGlass = Color(0xB8101624)
    val SurfaceElevated = Color(0xFF161E31)
    val Border = Color(0x2894A3B8)
    val Cyan = Color(0xFF22D3EE)
    val Violet = Color(0xFF818CF8)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Rose = Color(0xFFFB7185)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioColors.Cyan,
    onPrimary = Color(0xFF04141C),
    secondary = StudioColors.Violet,
    onSecondary = Color(0xFF090B1A),
    tertiary = StudioColors.Emerald,
    background = StudioColors.Background,
    onBackground = StudioColors.TextPrimary,
    surface = StudioColors.Surface,
    onSurface = StudioColors.TextPrimary,
    surfaceVariant = StudioColors.SurfaceElevated,
    onSurfaceVariant = StudioColors.TextSecondary,
    outline = StudioColors.Border
)

@Composable
fun MPSoundProTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        content = content
    )
}
