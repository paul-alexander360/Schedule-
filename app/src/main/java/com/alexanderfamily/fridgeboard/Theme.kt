package com.alexanderfamily.fridgeboard

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
    val solidChips: Boolean, // appointments filled with their calendar colour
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
    solidChips = false,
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
    solidChips = true,
)

fun lookFor(key: String): Look = if (key == "paper") PaperLook else ChalkLook

val LocalLook = staticCompositionLocalOf { ChalkLook }

/** The board's text size (1 = normal), already applied to the screen's density. */
val LocalTextScale = staticCompositionLocalOf { 1f }

/** Handwritten chalk font for titles and event names. */
val Kalam = FontFamily(Font(R.font.kalam_bold, FontWeight.Bold))

/** The font for titles and event names: Kalam, or Nunito when the Clean font is picked. */
val TitleFont = mutableStateOf<FontFamily>(Kalam)

/** Nunito body font (one variable font file, all weights). */
@OptIn(ExperimentalTextApi::class)
private fun nunito(w: Int) = Font(
    R.font.nunito,
    weight = FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

val Nunito = FontFamily(nunito(500), nunito(700), nunito(800), nunito(900))

/** The font for everything else. */
val BodyFont = mutableStateOf<FontFamily>(Nunito)

/** Magnet colours used for people and calendars. */
val MagnetColors = listOf(
    Color(0xFF2F6FDE), Color(0xFFE8452C), Color(0xFF1F9D6B), Color(0xFFF2A516),
    Color(0xFF8B5CF6), Color(0xFFE0589B), Color(0xFF0EA5B7), Color(0xFF6B7280),
)

/**
 * Changes made in Settings → Appearance, on top of the starting look.
 * A null colour or switch means "use the look's own".
 */
data class Appearance(
    val page: Long? = null,
    val panel: Long? = null,
    val accent: Long? = null,
    val rounded: Boolean? = null,
    val shadow: Boolean? = null,
    val solidChips: Boolean? = null,
    val base: String = "chalk",   // the look the custom one starts from
    val font: String = "chalk",   // titles: chalk, clean, serif or plain
    val bodyFont: String = "rounded", // everything else: rounded, serif or plain
    val textScale: Float = 1f,
) {
}

private fun Color.dark() = luminance() < 0.4f
private fun Color.mix(o: Color, t: Float) = lerp(this, o, t)

/** The look with the Appearance changes applied. Text colours follow the background so they stay readable. */
fun Look.customized(a: Appearance): Look {
    var l = this
    a.page?.let {
        val c = Color(it)
        val d = c.dark()
        val edge = if (d) Color.White else Color.Black
        l = l.copy(
            page = c,
            header = c.mix(edge, 0.05f),
            headerLine = c.mix(edge, 0.13f),
            headerButton = c.mix(Color.White, if (d) 0.12f else 0.35f),
            ink = if (d) Color(0xFFF7F5EF) else Color(0xFF2A2622),
            mute = if (d) Color(0xFFC3CCD2) else c.mix(Color.Black, 0.55f),
        )
    }
    a.panel?.let {
        val c = Color(it)
        val d = c.dark()
        l = l.copy(
            panel = c,
            panelInk = if (d) Color(0xFFF7F5EF) else Color(0xFF2A2622),
            panelMute = if (d) Color(0xFFC3CCD2) else c.mix(Color.Black, 0.5f),
            panelSoft = if (d) Color(0x17FFFFFF) else c.mix(Color.Black, 0.04f),
            navBg = c,
            navInk = if (d) Color(0xFFF7F5EF) else Color(0xFF2A2622),
            navLine = if (d) Color(0x2EFFFFFF) else c.mix(Color.Black, 0.15f),
        )
    }
    a.accent?.let { l = l.copy(accent = Color(it)) }
    a.rounded?.let { l = l.copy(rounded = it) }
    a.shadow?.let { l = l.copy(shadow = it) }
    a.solidChips?.let { l = l.copy(solidChips = it) }
    return l
}

fun titleFontOf(a: Appearance?): FontFamily = when (a?.font) {
    "clean" -> Nunito
    "serif" -> FontFamily.Serif
    "plain" -> FontFamily.SansSerif
    else -> Kalam
}

fun bodyFontOf(a: Appearance?): FontFamily = when (a?.bodyFont) {
    "serif" -> FontFamily.Serif
    "plain" -> FontFamily.SansSerif
    else -> Nunito
}

/** Fonts in use on the board: a custom look's picks (null means a built-in look). */
fun applyFonts(a: Appearance?) {
    TitleFont.value = titleFontOf(a)
    BodyFont.value = bodyFontOf(a)
}

/** A custom look's whole set of colours, or the built-in look (null). */
fun boardLook(lookKey: String, a: Appearance?): Look =
    if (a == null) lookFor(lookKey) else lookFor(a.base).customized(a)

/** A look saved with a name in Looks. Picked as "saved:<id>". */
data class SavedLook(val id: String, val name: String, val a: Appearance)

/** The custom choices behind a look key: null for Chalk Board and Paper. */
fun appearanceFor(lookKey: String, custom: Appearance, saved: List<SavedLook>): Appearance? = when {
    lookKey == "custom" -> custom
    lookKey.startsWith("saved:") -> saved.firstOrNull { "saved:" + it.id == lookKey }?.a
    else -> null
}

/** Readable text colour on top of [c]. */
fun inkOn(c: Color): Color = if (c.dark()) Color.White else Color(0xFF2A2622)

/** Colour choices offered in Looks → custom look. */
val PageSwatches = listOf(
    0xFFD6BF98, 0xFFFAF6EC, 0xFFC9D6C3, 0xFFCFE0EC, 0xFFEED6D3, 0xFFDAD3EA, 0xFF3A4552, 0xFF22262B,
)
val PanelSwatches = listOf(
    0xFF263C50, 0xFF2F4A3A, 0xFF2B2B2B, 0xFF4A3550, 0xFFFFFDF8, 0xFFFFF4D6, 0xFFE6F2EA, 0xFFE4EEF7,
)
val AccentSwatches = listOf(
    0xFFF4C95D, 0xFF2F5D8A, 0xFFE8452C, 0xFF1F9D6B, 0xFF8B5CF6, 0xFFE0589B, 0xFF0EA5B7, 0xFFF28C28,
)
