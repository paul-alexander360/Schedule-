package com.alexanderfamily.fridgeboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LOOKS = listOf("chalk" to "Chalk Board", "paper" to "Paper", "custom" to "Custom")
private val BASES = listOf("chalk" to "Chalk Board", "paper" to "Paper")
private val SIZES = listOf(0.9f to "Small", 1f to "Normal", 1.12f to "Large", 1.25f to "Extra large")
private val TITLE_FONTS = listOf("chalk" to "Handwritten", "clean" to "Rounded", "serif" to "Serif", "plain" to "Plain")
private val BODY_FONTS = listOf("rounded" to "Rounded", "serif" to "Serif", "plain" to "Plain")

/** Menu → Looks: Chalk Board, Paper, or Custom with a sample and colour and font choices. */
@Composable
fun LooksScreen(lookKey: String, onLook: (String) -> Unit, a: Appearance, onChange: (Appearance) -> Unit) {
    val look = LocalLook.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Looks", style = body(28.sp, 900, look.ink))

        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NavBar(
                items = LOOKS.map { it.second },
                selected = LOOKS.indexOfFirst { it.first == lookKey },
                thickBefore = -1,
                onClick = { onLook(LOOKS[it].first) },
            )
            Text(
                when (lookKey) {
                    "paper" -> "Paper: light cream with thin-lined day boxes."
                    "custom" -> "Custom: your own colours and fonts. Changes show right away on every screen."
                    else -> "Chalk Board: tan with dark chalkboard days."
                },
                style = body(14.sp, 700, look.panelMute),
            )
            Spacer(Modifier.height(4.dp))
            Preview()
        }

        if (lookKey == "custom") CustomCard(a, onChange)
    }
}

@Composable
private fun CustomCard(a: Appearance, onChange: (Appearance) -> Unit) {
    val look = LocalLook.current
    val base = lookFor(a.base)
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Custom look", style = body(20.sp, 900, look.panelInk))

        Label("Start from")
        Choice(BASES.map { it.second }, BASES.indexOfFirst { it.first == a.base }.coerceAtLeast(0)) {
            onChange(a.copy(base = BASES[it].first))
        }

        Label("Background")
        Swatches(PageSwatches, a.page, base.page) { onChange(a.copy(page = it)) }
        Label("Day boxes and cards")
        Swatches(PanelSwatches, a.panel, base.panel) { onChange(a.copy(panel = it)) }
        Label("Highlight (today and buttons)")
        Swatches(AccentSwatches, a.accent, base.accent) { onChange(a.copy(accent = it)) }

        Label("Titles and appointment names")
        Choice(TITLE_FONTS.map { it.second }, TITLE_FONTS.indexOfFirst { it.first == a.font }.coerceAtLeast(0)) {
            onChange(a.copy(font = TITLE_FONTS[it].first))
        }
        Label("Everything else")
        Choice(BODY_FONTS.map { it.second }, BODY_FONTS.indexOfFirst { it.first == a.bodyFont }.coerceAtLeast(0)) {
            onChange(a.copy(bodyFont = BODY_FONTS[it].first))
        }
        Label("Text size")
        Choice(SIZES.map { it.second }, SIZES.indexOfFirst { it.first == a.textScale }.coerceAtLeast(0)) {
            onChange(a.copy(textScale = SIZES[it].first))
        }

        Label("Appointments")
        Choice(listOf("Tinted", "Solid colour"), if (look.solidChips) 1 else 0) {
            onChange(a.copy(solidChips = (it == 1).takeIf { v -> v != base.solidChips }))
        }
        Label("Corners")
        Choice(listOf("Rounded", "Square"), if (look.rounded) 0 else 1) {
            onChange(a.copy(rounded = (it == 0).takeIf { v -> v != base.rounded }))
        }
        Label("Edges")
        Choice(listOf("Soft shadow", "Thin line"), if (look.shadow) 0 else 1) {
            onChange(a.copy(shadow = (it == 0).takeIf { v -> v != base.shadow }))
        }

        if (a.copy(base = Appearance().base) != Appearance()) {
            Spacer(Modifier.height(4.dp))
            GhostButton("Start over from ${BASES.first { it.first == a.base }.second}") { onChange(Appearance(base = a.base)) }
        }
    }
}

@Composable
private fun Label(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(text, style = body(15.sp, 800, LocalLook.current.panelMute))
}

@Composable
private fun Choice(items: List<String>, selected: Int, onClick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        NavBar(items = items, selected = selected, thickBefore = -1, onClick = onClick)
    }
}

/** "Look's own" plus a row of colour dots. The picked one has a ring. */
@Composable
private fun Swatches(colors: List<Long>, picked: Long?, own: Color, onPick: (Long?) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(own, picked == null, "Look’s own") { onPick(null) }
        for (c in colors) Dot(Color(c), picked == c, null) { onPick(c) }
    }
}

@Composable
private fun Dot(c: Color, on: Boolean, label: String?, onClick: () -> Unit) {
    val look = LocalLook.current
    val ring = if (on) look.panelInk else Color.Transparent
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .border(3.dp, ring, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .then(if (label == null) Modifier.size(34.dp) else Modifier.height(34.dp))
                .clip(RoundedCornerShape(50))
                .background(c)
                .border(1.dp, look.panelMute.copy(alpha = 0.5f), RoundedCornerShape(50))
                .then(if (label != null) Modifier.padding(horizontal = 12.dp) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (label != null) Text(label, style = body(13.sp, 800, inkOn(c)))
            else if (on) Text("✓", style = body(16.sp, 900, inkOn(c)))
        }
    }
}

/** A small sample day so the choices can be seen together. */
@Composable
private fun Preview() {
    val look = LocalLook.current
    Text("Preview", style = body(15.sp, 800, look.panelMute))
    Box(
        Modifier
            .fillMaxWidth()
            .clip(panelShape(14.dp))
            .background(look.page)
            .padding(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SampleDay("Mon", 14, today = true, modifier = Modifier.weight(1f))
            SampleDay("Tue", 15, today = false, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SampleDay(name: String, day: Int, today: Boolean, modifier: Modifier) {
    val look = LocalLook.current
    Column(modifier.panel(16.dp, highlight = today).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, style = body(13.sp, 800, if (today) look.accent else look.panelMute))
        Text("$day", style = chalk(24.sp, if (today) look.accent else look.panelInk))
        SampleChip(if (today) "Soccer practice" else "Dentist", if (today) "4:00 PM" else "9:30 AM", MagnetColors[if (today) 0 else 3])
    }
}

@Composable
private fun SampleChip(title: String, time: String, c: Color) {
    val look = LocalLook.current
    val solid = look.solidChips
    val bg = if (solid) c else lerp(look.panel, c, 0.16f)
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(panelShape(11.dp))
            .background(bg)
            .padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        if (!solid) Box(Modifier.width(5.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(c))
        Column(Modifier.padding(start = if (solid) 4.dp else 6.dp)) {
            Text(title, style = chalk(15.sp, if (solid) Color.White else look.panelInk), maxLines = 1)
            Text(time, style = body(12.sp, 700, if (solid) Color.White.copy(alpha = 0.9f) else lerp(c, Color.White, 0.45f)))
        }
    }
}

