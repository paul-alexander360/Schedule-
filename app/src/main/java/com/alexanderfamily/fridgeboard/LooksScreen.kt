package com.alexanderfamily.fridgeboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val BASES = listOf("chalk" to "Chalk Board", "paper" to "Paper")
private val SIZES = listOf(0.9f to "Small", 1f to "Normal", 1.12f to "Large", 1.25f to "Extra large")
private val TITLE_FONTS = listOf("chalk" to "Handwritten", "clean" to "Rounded", "serif" to "Serif", "plain" to "Plain")
private val BODY_FONTS = listOf("rounded" to "Rounded", "serif" to "Serif", "plain" to "Plain")

/** A look being made or changed. Nothing reaches the board until Ready to go or Save. */
private data class Draft(val a: Appearance, val savedId: String?, val name: String)

/**
 * Menu → Looks. The looks fill rows left to right: Chalk Board, Paper, then each saved look.
 * Making or changing a look only changes the preview until Ready to go or Save look.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LooksScreen(
    lookKey: String,
    custom: Appearance,
    saved: List<SavedLook>,
    onUpdate: (key: String, custom: Appearance, saved: List<SavedLook>) -> Unit,
) {
    val look = LocalLook.current
    var draft by remember { mutableStateOf<Draft?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    // Start a new look from whatever is showing now.
    fun startNew() {
        val now = appearanceFor(lookKey, custom, saved) ?: Appearance(base = if (lookKey == "paper") "paper" else "chalk")
        draft = Draft(now, null, "")
    }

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LookTile("Chalk Board", null, "chalk", lookKey == "chalk") { draft = null; onUpdate("chalk", custom, saved) }
                LookTile("Paper", null, "paper", lookKey == "paper") { draft = null; onUpdate("paper", custom, saved) }
                for (s in saved) {
                    LookTile(s.name, s.a, s.a.base, lookKey == "saved:" + s.id) { draft = null; onUpdate("saved:" + s.id, custom, saved) }
                }
                if (lookKey == "custom") LookTile("Custom (not saved)", custom, custom.base, true) {}
                NewTile { startNew() }
            }

            val current = saved.firstOrNull { "saved:" + it.id == lookKey }
            if (draft == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        current != null -> {
                            GhostButton("Change this look") { draft = Draft(current.a, current.id, current.name) }
                            if (confirmDelete == current.id) {
                                GhostButton("Yes, delete ${current.name}") {
                                    confirmDelete = null
                                    onUpdate("chalk", custom, saved.filter { it.id != current.id })
                                }
                                GhostButton("Keep it") { confirmDelete = null }
                            } else {
                                GhostButton("Delete") { confirmDelete = current.id }
                            }
                        }
                        lookKey == "custom" -> GhostButton("Change this look") { draft = Draft(custom, null, "") }
                        else -> GhostButton("Make my own look from this one") { startNew() }
                    }
                }
                Preview(appearanceFor(lookKey, custom, saved), lookKey)
            }
        }

        draft?.let { d -> Editor(d, onDraft = { draft = it }, onCancel = { draft = null },
            onReady = {
                // Ready to go: show it on the whole board. A saved look being changed keeps the changes.
                if (d.savedId != null) {
                    val next = saved.map { if (it.id == d.savedId) it.copy(a = d.a) else it }
                    onUpdate("saved:" + d.savedId, custom, next)
                } else {
                    onUpdate("custom", d.a, saved)
                }
                draft = null
            },
            onSave = { name ->
                val n = name.trim().ifBlank { "My look" }.take(24)
                val next: List<SavedLook>
                val id: String
                if (d.savedId != null) {
                    id = d.savedId
                    next = saved.map { if (it.id == id) it.copy(name = n, a = d.a) else it }
                } else {
                    id = java.lang.Long.toString(System.currentTimeMillis(), 36)
                    next = saved + SavedLook(id, n, d.a)
                }
                onUpdate("saved:$id", custom, next)
                draft = null
            },
        ) }
    }
}

/** One look to pick: three colour stripes and its name. */
@Composable
private fun LookTile(name: String, a: Appearance?, key: String, on: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    val l = boardLook(key, a)
    Column(
        Modifier
            .width(138.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(if (on) 3.dp else 1.dp, if (on) look.accent else look.panelMute.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(8.dp)).background(l.page).padding(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(if (l.rounded) 6.dp else 0.dp)).background(l.panel))
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(if (l.rounded) 6.dp else 0.dp)).background(l.panel)
                        .border(2.dp, l.accent, RoundedCornerShape(if (l.rounded) 6.dp else 0.dp)),
                )
            }
        }
        Text(
            name,
            style = body(14.sp, 800, look.panelInk).copy(fontFamily = titleFontOf(a)),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NewTile(onClick: () -> Unit) {
    val look = LocalLook.current
    Box(
        Modifier
            .width(138.dp)
            .height(86.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, look.panelMute.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("+ New look", style = body(15.sp, 900, look.panelInk))
    }
}

/** The look being made: preview on top, then the choices, then Save look and Ready to go. */
@Composable
private fun Editor(d: Draft, onDraft: (Draft) -> Unit, onCancel: () -> Unit, onReady: () -> Unit, onSave: (String) -> Unit) {
    val look = LocalLook.current
    val a = d.a
    val base = lookFor(a.base)
    val shown = base.customized(a)
    fun change(n: Appearance) = onDraft(d.copy(a = n))
    var name by remember(d.savedId) { mutableStateOf(d.name) }
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (d.savedId != null) "Change ${d.name}" else "New look", style = body(20.sp, 900, look.panelInk))
        Text("Only the preview changes until you tap Ready to go or Save look.", style = body(14.sp, 700, look.panelMute))
        Preview(a, a.base)

        Label("Start from")
        Choice(BASES.map { it.second }, BASES.indexOfFirst { it.first == a.base }.coerceAtLeast(0)) {
            change(a.copy(base = BASES[it].first))
        }

        Label("Background")
        Swatches(PageSwatches, a.page, base.page) { change(a.copy(page = it)) }
        Label("Day boxes and cards")
        Swatches(PanelSwatches, a.panel, base.panel) { change(a.copy(panel = it)) }
        Label("Highlight (today and buttons)")
        Swatches(AccentSwatches, a.accent, base.accent) { change(a.copy(accent = it)) }

        Label("Titles and appointment names")
        Choice(TITLE_FONTS.map { it.second }, TITLE_FONTS.indexOfFirst { it.first == a.font }.coerceAtLeast(0)) {
            change(a.copy(font = TITLE_FONTS[it].first))
        }
        Label("Everything else")
        Choice(BODY_FONTS.map { it.second }, BODY_FONTS.indexOfFirst { it.first == a.bodyFont }.coerceAtLeast(0)) {
            change(a.copy(bodyFont = BODY_FONTS[it].first))
        }
        Label("Text size")
        Choice(SIZES.map { it.second }, SIZES.indexOfFirst { it.first == a.textScale }.coerceAtLeast(0)) {
            change(a.copy(textScale = SIZES[it].first))
        }

        Label("Appointments")
        Choice(listOf("Tinted", "Solid colour"), if (shown.solidChips) 1 else 0) {
            change(a.copy(solidChips = (it == 1).takeIf { v -> v != base.solidChips }))
        }
        Label("Corners")
        Choice(listOf("Rounded", "Square"), if (shown.rounded) 0 else 1) {
            change(a.copy(rounded = (it == 0).takeIf { v -> v != base.rounded }))
        }
        Label("Edges")
        Choice(listOf("Soft shadow", "Thin line"), if (shown.shadow) 0 else 1) {
            change(a.copy(shadow = (it == 0).takeIf { v -> v != base.shadow }))
        }

        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(look.navLine))
        Label("Save it with a name to add it to your looks")
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(24) },
            singleLine = true,
            label = { Text("Look name") },
            textStyle = body(17.sp, 800, look.panelInk),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = look.panelInk,
                unfocusedTextColor = look.panelInk,
                focusedBorderColor = look.accent,
                unfocusedBorderColor = look.panelMute,
                focusedLabelColor = look.accent,
                unfocusedLabelColor = look.panelMute,
                cursorColor = look.accent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SmallButton("Ready to go") { onReady() }
            SmallButton("Save look") { onSave(name) }
            GhostButton("Cancel") { onCancel() }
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

/** Two sample days drawn in look [a] (null: Chalk Board or Paper), without changing the board. */
@Composable
private fun Preview(a: Appearance?, key: String) {
    val outer = LocalLook.current
    val l = boardLook(key, a)
    val f = PreviewFonts(titleFontOf(a), bodyFontOf(a))
    val density = LocalDensity.current
    // The board's text size is already in density: swap it for the preview's own size.
    val fontScale = density.fontScale / LocalTextScale.current * (a?.textScale ?: 1f)
    Text("Preview", style = body(15.sp, 800, outer.panelMute))
    CompositionLocalProvider(LocalLook provides l, LocalDensity provides Density(density.density, fontScale)) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(panelShape(14.dp))
                .background(l.page)
                .border(1.dp, outer.panelMute.copy(alpha = 0.3f), panelShape(14.dp))
                .padding(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SampleDay(f, "Mon", 14, today = true, modifier = Modifier.weight(1f))
                SampleDay(f, "Tue", 15, today = false, modifier = Modifier.weight(1f))
            }
        }
    }
}

private class PreviewFonts(val title: FontFamily, val body: FontFamily)

private fun TextStyle.inFont(f: FontFamily) = copy(fontFamily = f)

@Composable
private fun SampleDay(f: PreviewFonts, name: String, day: Int, today: Boolean, modifier: Modifier) {
    val look = LocalLook.current
    Column(modifier.panel(16.dp, highlight = today).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, style = body(13.sp, 800, if (today) look.accent else look.panelMute).inFont(f.body))
        Text("$day", style = chalk(24.sp, if (today) look.accent else look.panelInk).inFont(f.title))
        SampleChip(f, if (today) "Soccer practice" else "Dentist", if (today) "4:00 PM" else "9:30 AM", MagnetColors[if (today) 0 else 3])
        Text("Dinner: Tacos", style = body(13.sp, 700, look.panelMute).inFont(f.body), maxLines = 1)
    }
}

@Composable
private fun SampleChip(f: PreviewFonts, title: String, time: String, c: Color) {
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
            Text(title, style = chalk(15.sp, if (solid) Color.White else look.panelInk).inFont(f.title), maxLines = 1)
            Text(time, style = body(12.sp, 700, if (solid) Color.White.copy(alpha = 0.9f) else lerp(c, Color.White, 0.45f)).inFont(f.body))
        }
    }
}
