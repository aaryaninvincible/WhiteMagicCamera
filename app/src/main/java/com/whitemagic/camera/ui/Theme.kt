package com.whitemagic.camera.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.whitemagic.camera.R

/** Nothing-inspired monochrome palette: true black, off-white glyphs, one red accent. */
object WmColors {
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF070707)
    val Surface2 = Color(0xFF101010)
    val Surface3 = Color(0xFF161616)
    val White = Color(0xFFF3F3EF)
    val Gray = Color(0xFF8E8E89)
    val Dim = Color(0xFF5C5C58)
    val Line = Color(0xFF2A2A28)
    val LineSoft = Color(0xFF1A1A19)
    val Red = Color(0xFFD71921)
    val Green = Color(0xFF7BD389)
    val Amber = Color(0xFFF2B84B)

    val White86 = Color(0xDBF3F3EF)
    val White70 = Color(0xB3F3F3EF)
    val White45 = Color(0x73F3F3EF)
    val White20 = Color(0x33F3F3EF)
    val White10 = Color(0x1AF3F3EF)
    val White05 = Color(0x0DF3F3EF)
    val RedSoft = Color(0x40D71921)
    val Scrim = Color(0xB8000000)
}

/** Doto (dot matrix) for brand and hero numerals, Space Grotesk for copy, Space Mono for labels. */
object WmFonts {
    val Doto = FontFamily(Font(R.font.doto))
    val Mono = FontFamily(
        Font(R.font.space_mono_regular, FontWeight.Normal),
        Font(R.font.space_mono_bold, FontWeight.Bold),
    )
    val Grotesk = FontFamily(Font(R.font.space_grotesk))
}

private val WmColorScheme = darkColorScheme(
    primary = WmColors.White,
    onPrimary = WmColors.Black,
    secondary = WmColors.White,
    onSecondary = WmColors.Black,
    background = WmColors.Black,
    onBackground = WmColors.White,
    surface = WmColors.Black,
    onSurface = WmColors.White,
    surfaceVariant = WmColors.Surface2,
    onSurfaceVariant = WmColors.Gray,
    outline = WmColors.Line,
    error = WmColors.Red,
    onError = WmColors.White,
    scrim = WmColors.Black,
)

@Composable
fun WhiteMagicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WmColorScheme,
        typography = Typography(),
        content = content,
    )
}
