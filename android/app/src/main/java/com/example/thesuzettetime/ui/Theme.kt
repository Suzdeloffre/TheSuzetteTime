package com.example.thesuzettetime.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.thesuzettetime.R

object Steampunk {
    val Brass = Color(0xFFB5893B)
    val Copper = Color(0xFFB87333)
    val Paper = Color(0xFFEFE3C8)
    val Ink = Color(0xFF2B2118)
    val Wax = Color(0xFF7A1C1C)

    /** IM Fell English (titles) and Old Standard TT (text), both under the SIL Open Font License. */
    val TitleFont = FontFamily(Font(R.font.imfell))
    val BodyFont = FontFamily(Font(R.font.oldstandard), Font(R.font.oldstandard_bold, FontWeight.Bold))

    /** Special Elite (typewriter, Apache 2.0 on google/fonts) for the selection reports. */
    val ReportFont = FontFamily(Font(R.font.specialelite))
    val AgedPaper = Color(0xFFE2D1AB)
    val DeepBrass = Color(0xFF7D5A1E)
}

private val colors = lightColorScheme(
    primary = Steampunk.Copper,
    onPrimary = Steampunk.Paper,
    secondary = Steampunk.Brass,
    onSecondary = Steampunk.Ink,
    background = Steampunk.Paper,
    onBackground = Steampunk.Ink,
    surface = Steampunk.Paper,
    onSurface = Steampunk.Ink,
)

private val typography = Typography(
    headlineLarge = TextStyle(fontFamily = Steampunk.TitleFont, fontSize = 34.sp),
    headlineMedium = TextStyle(fontFamily = Steampunk.TitleFont, fontSize = 26.sp),
    titleLarge = TextStyle(fontFamily = Steampunk.TitleFont, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = Steampunk.TitleFont, fontSize = 18.sp),
    bodyLarge = TextStyle(fontFamily = Steampunk.BodyFont, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = Steampunk.BodyFont, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = Steampunk.BodyFont, fontSize = 14.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontFamily = Steampunk.BodyFont, fontSize = 12.sp),
)

@Composable
fun SuzetteTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
