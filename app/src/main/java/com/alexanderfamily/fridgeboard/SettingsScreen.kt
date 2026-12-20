package com.alexanderfamily.fridgeboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import java.time.LocalDate
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LOOKS = listOf("chalk" to "Chalk Board", "paper" to "Paper")

@Composable
fun SettingsScreen(
    lookKey: String,
    onLook: (String) -> Unit,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    cal: CalState,
) {
    val look = LocalLook.current
    val ctx = LocalContext.current
    val calendars by produceState(emptyList<CalInfo>(), cal.version, cal.permission) {
        value = withContext(Dispatchers.IO) { CalendarRepo.calendars(ctx) }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", style = body(28.sp, 900, look.ink))

        AppearanceCard(lookKey, onLook, appearance, onAppearance)

        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp)) {
            Text("Google accounts on this device", style = body(15.sp, 800, look.panelMute))
            Spacer(Modifier.height(6.dp))
            if (!cal.permission) {
                Text(
                    if (cal.askedAndDenied) "Calendar access is turned off. Open the app settings, tap Permissions, then Calendars, and allow it."
                    else "Allow Fridge Board to read the calendars on this device.",
                    style = body(16.sp, 700, look.panelInk),
                )
                Spacer(Modifier.height(8.dp))
                SmallButton(if (cal.askedAndDenied) "Open app settings" else "Connect Google Calendar") {
                    if (cal.askedAndDenied) cal.openAppSettings() else cal.connect()
                }
            } else if (calendars.isEmpty()) {
                Text("No calendars found on this device yet.", style = body(16.sp, 700, look.panelInk))
            } else {
                CalendarChoices(calendars, cal)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Calendars come from the Google accounts on this device. To add the family calendar, add the " +
                    "2002alexanderfamilycalendar Google account in the device’s Settings → Accounts (or share the calendar " +
                    "with an account already there), and make sure Calendar sync is on for it.",
                style = body(14.sp, 700, look.panelMute),
            )
        }

        DriveCard()

        SlideshowCard()

        KeepCard()

        UpdateCard()

        Spacer(Modifier.height(8.dp))
        Text("Version ${BuildConfig.VERSION_NAME}", style = body(14.sp, 800, look.mute))
    }
}

/** Accounts to add, then each account's calendars: tick to show, Rename, Remove. */
@Composable
private fun CalendarChoices(calendars: List<CalInfo>, cal: CalState) {
    val look = LocalLook.current
    val p = cal.prefs
    val accounts = CalendarRepo.accounts(calendars)
    var renaming by remember { mutableStateOf<Long?>(null) }
    var showRemoved by remember { mutableStateOf(false) }

    Text(
        "Add the accounts whose calendars belong on the board.",
        style = body(15.sp, 700, look.panelMute),
    )
    for ((i, a) in accounts.withIndex()) {
        val on = p.accountOn(a)
        val count = calendars.count { it.account.equals(a, ignoreCase = true) && it.id !in p.removed }
        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(look.navLine))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a, style = body(17.sp, 800, look.panelInk))
                Text(
                    if (on) "Added · $count calendar${if (count == 1) "" else "s"}" else "Not on the board",
                    style = body(13.sp, 700, look.panelMute),
                )
            }
            Spacer(Modifier.width(10.dp))
            if (on) {
                GhostButton("Remove account") {
                    val base = if (p.chosen) p.accounts else accounts.map { it.lowercase() }.toSet()
                    cal.setPrefs(p.copy(chosen = true, accounts = base - a.lowercase()))
                }
            } else {
                SmallButton("+ Add") {
                    cal.setPrefs(p.copy(chosen = true, accounts = p.accounts + a.lowercase()))
                }
            }
        }
    }

    val onBoard = calendars.filter { p.onBoard(it) }
    Spacer(Modifier.height(14.dp))
    Text("Calendars on the board", style = body(15.sp, 800, look.panelMute))
    Text(
        "Untick to hide one for now. Rename changes the name on the board. Remove takes it off the app completely.",
        style = body(15.sp, 700, look.panelMute),
    )
    if (onBoard.isEmpty()) {
        Text("Add an account above to see its calendars.", style = body(16.sp, 700, look.panelInk))
    }
    for (a in accounts) {
        val mine = onBoard.filter { it.account.equals(a, ignoreCase = true) }
        if (mine.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(a.substringBefore("@"), style = body(14.sp, 900, look.panelMute))
        }
        for (c in mine) {
            if (renaming == c.id) {
                RenameRow(c, p.nameOf(c), onSave = { v ->
                    val names = if (v.isBlank() || v.trim() == c.name) p.names - c.id else p.names + (c.id to v.trim())
                    cal.setPrefs(p.copy(names = names))
                    renaming = null
                }, onCancel = { renaming = null })
            } else {
            val shown = c.id !in p.hidden
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { cal.setPrefs(p.copy(hidden = if (shown) p.hidden + c.id else p.hidden - c.id)) }
                    .padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = shown,
                    onCheckedChange = { cal.setPrefs(p.copy(hidden = if (it) p.hidden - c.id else p.hidden + c.id)) },
                    colors = CheckboxDefaults.colors(checkedColor = Color(c.color), uncheckedColor = Color(c.color)),
                )
                Column(Modifier.weight(1f)) {
                    Text(p.nameOf(c), style = body(17.sp, 800, look.panelInk))
                    if (p.nameOf(c) != c.name) Text("Google name: ${c.name}", style = body(13.sp, 700, look.panelMute))
                }
                TextLink("Rename", look.panelInk) { renaming = c.id }
                TextLink("Remove", Color(0xFFFF9B8A)) {
                    cal.setPrefs(p.copy(removed = p.removed + c.id))
                }
            }
            }
        }
    }

    val removed = calendars.filter { it.id in p.removed && p.accountOn(it.account) }
    if (removed.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        TextLink("Bring back removed calendars (${removed.size})", look.panelMute) { showRemoved = !showRemoved }
        if (showRemoved) {
            for (c in removed) {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.nameOf(c), Modifier.weight(1f), style = body(16.sp, 700, look.panelMute))
                    TextLink("Bring back", look.panelInk) { cal.setPrefs(p.copy(removed = p.removed - c.id)) }
                }
            }
        }
    }
}

@Composable
private fun RenameRow(c: CalInfo, current: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    val look = LocalLook.current
    var text by remember(c.id) { mutableStateOf(current) }
    Column(Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp, bottom = 6.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(30) },
            singleLine = true,
            label = { Text("Name on the board") },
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
        Text(
            "Leave it empty to use the Google name (${c.name}).",
            style = body(13.sp, 700, look.panelMute),
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("Save") { onSave(text) }
            GhostButton("Cancel") { onCancel() }
        }
    }
}

@Composable
private fun GhostButton(label: String, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(
        Modifier
            .clip(panelShape(12.dp))
            .background(look.panelSoft)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(label, style = body(15.sp, 800, look.panelInk))
    }
}

@Composable
private fun TextLink(label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 10.dp)) {
        Text(label, style = body(15.sp, 800, color))
    }
}

private val SIZES = listOf(0.9f to "Small", 1f to "Normal", 1.12f to "Large", 1.25f to "Extra large")

/** Starting look, then colours, corners, shadows, appointment style, font and text size. */
@Composable
private fun AppearanceCard(lookKey: String, onLook: (String) -> Unit, a: Appearance, onChange: (Appearance) -> Unit) {
    val look = LocalLook.current
    val base = lookFor(lookKey)
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Appearance", style = body(20.sp, 900, look.panelInk))
        Text(
            "Changes show right away on every screen. Pick a starting look, then change any part of it.",
            style = body(14.sp, 700, look.panelMute),
        )

        Label("Starting look")
        NavBar(
            items = LOOKS.map { it.second },
            selected = LOOKS.indexOfFirst { it.first == lookKey },
            thickBefore = -1,
            onClick = { onLook(LOOKS[it].first) },
        )
        Text(
            "Chalk Board: tan with dark chalkboard days. Paper: light cream with thin-lined day boxes.",
            style = body(14.sp, 700, look.panelMute),
        )

        Label("Background")
        Swatches(PageSwatches, a.page, base.page) { onChange(a.copy(page = it)) }
        Label("Day boxes and cards")
        Swatches(PanelSwatches, a.panel, base.panel) { onChange(a.copy(panel = it)) }
        Label("Highlight (today and buttons)")
        Swatches(AccentSwatches, a.accent, base.accent) { onChange(a.copy(accent = it)) }

        Label("Appointments")
        Choice(
            listOf("Tinted", "Solid colour"),
            if (look.solidChips) 1 else 0,
        ) { onChange(a.copy(solidChips = (it == 1).takeIf { v -> v != base.solidChips })) }

        Label("Corners")
        Choice(listOf("Rounded", "Square"), if (look.rounded) 0 else 1) {
            onChange(a.copy(rounded = (it == 0).takeIf { v -> v != base.rounded }))
        }

        Label("Shadows")
        Choice(listOf("Soft shadow", "Thin line"), if (look.shadow) 0 else 1) {
            onChange(a.copy(shadow = (it == 0).takeIf { v -> v != base.shadow }))
        }

        Label("Titles and appointment names")
        Choice(listOf("Handwritten", "Clean"), if (a.font == "clean") 1 else 0) {
            onChange(a.copy(font = if (it == 1) "clean" else "chalk"))
        }

        Label("Text size")
        Choice(SIZES.map { it.second }, SIZES.indexOfFirst { it.first == a.textScale }.coerceAtLeast(0)) {
            onChange(a.copy(textScale = SIZES[it].first))
        }

        Spacer(Modifier.height(4.dp))
        Preview()

        if (!a.isDefault) {
            Spacer(Modifier.height(4.dp))
            GhostButton("Reset to the ${LOOKS.first { it.first == lookKey }.second} look") { onChange(Appearance()) }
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

private val CUSHIONS = listOf(0 to "No extra", 5 to "5 min", 10 to "10 min", 15 to "15 min")

/** Home address, TomTom key, leave-by cushion and the alert test. */
@Composable
private fun DriveCard() {
    val look = LocalLook.current
    val t = LocalTraffic.current ?: return
    val p = t.prefs
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Drive time and traffic", style = body(15.sp, 800, look.panelMute))
        Text(t.engine.status.value.ifBlank { "Checking…" }, style = body(16.sp, 700, look.panelInk))

        SavedField(
            label = "Home address",
            value = p.home,
            hint = "Directions to appointments start here.",
            onSave = { t.setPrefs(p.copy(home = it.trim())) },
        )
        SavedField(
            label = "TomTom key",
            value = p.key,
            hint = "From my.tomtom.com → API keys. It stays on this device only.",
            onSave = { t.setPrefs(p.copy(key = it.trim())) },
        )

        Text("Leave-by time adds a cushion of", style = body(15.sp, 800, look.panelMute))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            NavBar(
                items = CUSHIONS.map { it.second },
                selected = CUSHIONS.indexOfFirst { it.first == p.buffer },
                thickBefore = -1,
                onClick = { t.setPrefs(p.copy(buffer = CUSHIONS[it].first)) },
            )
        }

        val testing = t.engine.testing(p)
        Text(
            "Traffic is checked 2 hours, 1½ hours, 1 hour, 45, 30 and 15 minutes before each appointment. " +
                "If traffic adds 15 minutes or more, the appointment blinks red.",
            style = body(14.sp, 700, look.panelMute),
        )
        GhostButton(if (testing) "Turn off traffic alert test" else "Test traffic alerts today") {
            t.setPrefs(p.copy(testDay = if (testing) "" else LocalDate.now().toString()))
        }
    }
}

/** A text box with its own Save button, so typing doesn't change anything until saved. */
@Composable
private fun SavedField(label: String, value: String, hint: String, onSave: (String) -> Unit) {
    val look = LocalLook.current
    var text by remember(value) { mutableStateOf(value) }
    Column {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            label = { Text(label) },
            textStyle = body(17.sp, 700, look.panelInk),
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
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(hint, Modifier.weight(1f), style = body(13.sp, 700, look.panelMute))
            if (text != value) {
                Spacer(Modifier.width(8.dp))
                SmallButton("Save") { onSave(text) }
            }
        }
    }
}

private val IDLES = listOf(0 to "Never", 2 to "2 min", 5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min")
private val SECS = listOf(8 to "8 sec", 12 to "12 sec", 20 to "20 sec", 30 to "30 sec", 60 to "1 min")

/** When the slideshow starts by itself and how long each photo stays. */
@Composable
private fun SlideshowCard() {
    val look = LocalLook.current
    val show = LocalShow.current ?: return
    val p = show.prefs
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Slideshow", style = body(20.sp, 900, look.panelInk))
        Text("Start the slideshow after no one taps for", style = body(15.sp, 800, look.panelMute))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            NavBar(
                items = IDLES.map { it.second },
                selected = IDLES.indexOfFirst { it.first == p.idle },
                thickBefore = -1,
                onClick = { show.setPrefs(p.copy(idle = IDLES[it].first)) },
            )
        }
        Text("Each photo shows for", style = body(15.sp, 800, look.panelMute))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            NavBar(
                items = SECS.map { it.second },
                selected = SECS.indexOfFirst { it.first == p.secs },
                thickBefore = -1,
                onClick = { show.setPrefs(p.copy(secs = SECS[it].first)) },
            )
        }
        Text("Add photos from the menu: Photos. Tap anywhere to leave the slideshow.", style = body(14.sp, 700, look.panelMute))
    }
}

/** The shopping list goes to the phone through Google Keep: a link to get it. */
@Composable
private fun KeepCard() {
    val look = LocalLook.current
    val ctx = LocalContext.current
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Google Keep", style = body(20.sp, 900, look.panelInk))
        Text(
            "Send to Keep on the Shopping list puts the list in Google Keep. Install Keep here and sign in with the same Google account as your phone.",
            style = body(15.sp, 700, look.panelMute),
        )
        GhostButton("Get Google Keep") {
            try {
                ctx.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=com.google.android.keep"))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (_: Exception) {
                ctx.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.keep"))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}
