package com.alexanderfamily.fridgeboard

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/** Colours for one board look (Chalk Board or Paper). */
data class Look(
    val key: String,
    val page: Color,       // page background
    val header: Color,     // top bar
    val headerLine: Color,
    val headerButton: Color,
    val ink: Color,        // text on the page
    val mute: Color,       // secondary text on the page
    val panel: Color,      // day boxes and cards
    val panelInk: Color,   // text on panels
    val panelMute: Color,
    val panelSoft: Color,  // dinner box inside a day
    val accent: Color,     // today highlight
    val navBg: Color,
    val navInk: Color,
    val navLine: Color,
    val rounded: Boolean,
    val shadow: Boolean,
)

val ChalkLook = Look(
    key = "chalk",
    page = Color(0xFFD6BF98),
    header = Color(0xFFCDB48A),
    headerLine = Color(0xFFBFA47A),
    headerButton = Color(0xFFE3D1B2),
    ink = Color(0xFF2B2319),
    mute = Color(0xFF5A4A35),
    panel = Color(0xFF263C50),
    panelInk = Color(0xFFF7F5EF),
    panelMute = Color(0xFFC3CCD2),
    panelSoft = Color(0x17FFFFFF),
    accent = Color(0xFFF4C95D),
    navBg = Color(0xFF263C50),
    navInk = Color(0xFFF7F5EF),
    navLine = Color(0x2EFFFFFF),
    rounded = true,
    shadow = true,
)

val PaperLook = Look(
    key = "paper",
    page = Color(0xFFFAF6EC),
    header = Color(0xFFFFFDF8),
    headerLine = Color(0xFFE2DBCD),
    headerButton = Color(0xFFF2EBDC),
    ink = Color(0xFF2A2622),
    mute = Color(0xFF8B847A),
    panel = Color(0xFFFFFDF8),
    panelInk = Color(0xFF2A2622),
    panelMute = Color(0xFF8B847A),
    panelSoft = Color(0xFFF5F0E4),
    accent = Color(0xFF2F5D8A),
    navBg = Color(0xFFFFFDF8),
    navInk = Color(0xFF2A2622),
    navLine = Color(0xFFD8D0C0),
    rounded = false,
    shadow = false,
)

fun lookFor(key: String): Look = if (key == "paper") PaperLook else ChalkLook

val LocalLook = staticCompositionLocalOf { ChalkLook }

/** Handwritten chalk font for titles and event names. */
val Kalam = FontFamily(Font(R.font.kalam_bold, FontWeight.Bold))

/** Nunito body font (one variable font file, all weights). */
@OptIn(ExperimentalTextApi::class)
private fun nunito(w: Int) = Font(
    R.font.nunito,
    weight = FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

val Nunito = FontFamily(nunito(500), nunito(700), nunito(800), nunito(900))

/** Magnet colours used for people and calendars. */
val MagnetColors = listOf(
    Color(0xFF2F6FDE), Color(0xFFE8452C), Color(0xFF1F9D6B), Color(0xFFF2A516),
    Color(0xFF8B5CF6), Color(0xFFE0589B), Color(0xFF0EA5B7), Color(0xFF6B7280),
)
