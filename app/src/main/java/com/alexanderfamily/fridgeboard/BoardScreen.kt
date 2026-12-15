package com.alexanderfamily.fridgeboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val MODE_LABELS = listOf("week" to "Week", "next7" to "Next 7 days", "2wk" to "2 weeks", "month" to "Month")

fun body(size: TextUnit, weight: Int, color: Color) =
    TextStyle(fontFamily = Nunito, fontWeight = FontWeight(weight), fontSize = size, color = color)

fun chalk(size: TextUnit, color: Color) =
    TextStyle(fontFamily = Kalam, fontWeight = FontWeight.Bold, fontSize = size, color = color, lineHeight = size * 1.1f)

@Composable
fun panelShape(r: Dp): Shape = RoundedCornerShape(if (LocalLook.current.rounded) r else 0.dp)

/** A day box or card: chalkboard panel with a soft drop shadow (Chalk) or a thin line (Paper). */
@Composable
fun Modifier.panel(r: Dp = 16.dp, highlight: Boolean = false): Modifier {
    val look = LocalLook.current
    val shape = panelShape(r)
    var m = this
    if (look.shadow) m = m.shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
    m = m.clip(shape).background(look.panel)
    m = when {
        highlight -> m.border(2.dp, look.accent, shape)
        !look.shadow -> m.border(1.dp, look.headerLine, shape)
        else -> m
    }
    return m
}

private fun weekStart(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

@Composable
fun BoardScreen(mode: String, onMode: (String) -> Unit, cal: CalState) {
    val look = LocalLook.current
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var cur by remember { mutableStateOf(today) }
    var detail by remember { mutableStateOf<Ev?>(null) }
    var mealDay by remember { mutableStateOf<LocalDate?>(null) }
    val onMeal: (LocalDate) -> Unit = { mealDay = it }

    val start: LocalDate
    val days: Int
    when (mode) {
        "next7" -> { start = cur; days = 7 }
        "2wk" -> { start = weekStart(cur); days = 14 }
        "month" -> {
            start = weekStart(cur.withDayOfMonth(1))
            val last = cur.withDayOfMonth(cur.lengthOfMonth())
            val span = java.time.temporal.ChronoUnit.DAYS.between(start, last).toInt() + 1
            days = ((span + 6) / 7) * 7
        }
        else -> { start = weekStart(cur); days = 7 }
    }
    val short = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    val title = if (mode == "month") {
        cur.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    } else {
        "${start.format(short)} – ${start.plusDays(days - 1L).format(short)}"
    }

    val from = if (start.isBefore(today)) start else today
    val lastDay = start.plusDays(days - 1L)
    val to = if (lastDay.isAfter(today)) lastDay else today
    val loaded by produceState(Pair(emptyList<CalInfo>(), emptyMap<LocalDate, List<Ev>>()), from, to, cal.version, cal.prefs, cal.permission) {
        value = withContext(Dispatchers.IO) {
            val cs = CalendarRepo.calendars(ctx)
            val shown = cs.filter { cal.prefs.shows(it) }.map { it.id }.toSet()
            Pair(cs, CalendarRepo.events(ctx, from, to, shown))
        }
    }
    val calendars = loaded.first
    val events = loaded.second
    val onTap: (Ev) -> Unit = { detail = it }

    fun step(dir: Int) {
        cur = when {
            dir == 0 -> today
            mode == "month" -> cur.withDayOfMonth(1).plusMonths(dir.toLong())
            mode == "2wk" -> cur.plusDays(14L * dir)
            else -> cur.plusDays(7L * dir)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Short screens (a phone held sideways): the whole board scrolls up and down,
        // and the day boxes keep a comfortable height.
        val short = maxHeight < 560.dp
        // Narrow screens (a phone held upright): the days keep a readable width
        // and the week scrolls sideways.
        val minGrid = if (mode == "month") 100.dp * 7 + 6.dp * 6 else 130.dp * 7 + 8.dp * 6
        val narrow = maxWidth - 48.dp < minGrid
        val stack = maxWidth < 600.dp
        val rows = days / 7
        // Upright screens: one week always fills most of the screen. Two weeks and
        // month scroll down to show the rest, and the two boxes sit below the days.
        val tall = !short && maxHeight > maxWidth
        val weekH = ((maxHeight - 150.dp) * 0.62f).coerceAtLeast(300.dp)
        val shortHeight = when {
            tall && mode == "month" -> 24.dp + (weekH * 0.5f).coerceAtLeast(110.dp) * rows
            tall -> weekH * rows + 8.dp * (rows - 1)
            mode == "month" -> 24.dp + 110.dp * rows
            rows > 1 -> 260.dp * rows + 8.dp * (rows - 1)
            else -> 340.dp
        }
        val scroll = short || tall

        Column(
            Modifier
                .fillMaxSize()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Text(title, style = body(if (stack) 22.sp else 28.sp, 900, look.ink))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                NavBar(
                    items = MODE_LABELS.map { it.second } + listOf("‹", "Today", "›"),
                    selected = MODE_LABELS.indexOfFirst { it.first == mode },
                    thickBefore = MODE_LABELS.size,
                    onClick = { i ->
                        if (i < MODE_LABELS.size) {
                            val m = MODE_LABELS[i].first
                            if (m == "next7") cur = today
                            onMode(m)
                        } else {
                            step(i - MODE_LABELS.size - 1)
                        }
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (scroll) Modifier.height(shortHeight) else Modifier.weight(1f))
                    .then(if (narrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            ) {
                Column(
                    Modifier
                        .fillMaxHeight()
                        .then(if (narrow) Modifier.width(minGrid) else Modifier.fillMaxWidth())
                ) {
                    if (mode == "month") {
                        MonthGrid(start, days, cur.monthValue, today, events)
                    } else {
                        for (r in 0 until rows) {
                            Row(
                                Modifier.weight(1f).fillMaxWidth().padding(bottom = if (r < rows - 1) 8.dp else 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (c in 0 until 7) {
                                    val d = start.plusDays((r * 7 + c).toLong())
                                    DayBox(d, d == today, showMonth = days > 7 || mode == "next7", big = rows == 1, events[d].orEmpty(), onTap, onMeal)
                                }
                            }
                        }
                    }
                }
            }
            ColorKey(calendars.filter { cal.prefs.shows(it) }.map { it.copy(name = cal.prefs.nameOf(it)) })
            Spacer(Modifier.height(10.dp))
            TodayPanel(stack, events[today].orEmpty(), cal, onTap, onMeal)
        }
    }
    detail?.let { EventDialog(it) { detail = null } }
    mealDay?.let { MealDialog(it) { mealDay = null } }
}

/** The navigation bar: one outlined bar of equal-height buttons with thin dividers. */
@Composable
fun NavBar(items: List<String>, selected: Int, thickBefore: Int, onClick: (Int) -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier
            .height(44.dp)
            .clip(panelShape(12.dp))
            .background(look.navBg)
            .border(1.dp, look.navLine, panelShape(12.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, label ->
            if (i > 0) {
                Box(Modifier.width(if (i == thickBefore) 3.dp else 1.dp).fillMaxHeight().background(look.navLine))
            }
            val on = i == selected
            Box(
                Modifier
                    .fillMaxHeight()
                    .background(if (on) look.navInk else Color.Transparent)
                    .clickable { onClick(i) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = body(15.sp, 800, if (on) look.navBg else look.navInk))
            }
        }
    }
}

@Composable
private fun RowScope.DayBox(
    d: LocalDate, isToday: Boolean, showMonth: Boolean, big: Boolean,
    evs: List<Ev>, onTap: (Ev) -> Unit, onMeal: (LocalDate) -> Unit,
) {
    val look = LocalLook.current
    val tint = if (isToday) look.accent else look.panelMute
    Column(Modifier.weight(1f).fillMaxHeight().panel(16.dp, highlight = isToday).padding(6.dp)) {
        Column(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 6.dp)) {
            val dn = d.format(DateTimeFormatter.ofPattern(if (showMonth) "EEE MMM" else "EEE", Locale.getDefault()))
            Text(dn, style = body(13.sp, 800, tint))
            Text("${d.dayOfMonth}", style = chalk(if (big) 30.sp else 24.sp, if (isToday) look.accent else look.panelInk))
        }
        // Short day boxes show each appointment as one line; taller boxes show more.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val per = if (maxHeight == Dp.Infinity || evs.isEmpty()) 999.dp else (maxHeight - 6.dp * (evs.size - 1)) / evs.size
            val detail = when {
                per < 60.dp -> 0
                per < 100.dp -> 1
                else -> 2
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (detail == 0) 4.dp else 6.dp),
            ) {
                for (e in evs) EvChip(e, onTap, detail)
            }
        }
        Spacer(Modifier.height(6.dp))
        DinnerBox(d, onMeal)
    }
}

/** Short time like 9am, 2:30pm. */
fun fmtT(t: LocalTime): String {
    val h = t.hour % 12
    val hh = if (h == 0) 12 else h
    val ap = if (t.hour < 12) "am" else "pm"
    return if (t.minute == 0) "$hh$ap" else "$hh:${"%02d".format(t.minute)}$ap"
}

fun timeText(e: Ev): String {
    val s = e.start ?: return "All day"
    val f = e.end
    return if (f != null && f != s) "${fmtT(s)}–${fmtT(f)}" else fmtT(s)
}

/** One appointment on a day: magnet colour bar, title in chalk, time underneath. */
@Composable
private fun EvChip(e: Ev, onTap: (Ev) -> Unit, detail: Int = 2) {
    val look = LocalLook.current
    val c = Color(e.color)
    val paper = !look.shadow
    val bg = if (paper) c else lerp(look.panel, c, 0.16f)
    val title = if (paper) Color.White else look.panelInk
    val sub = if (paper) Color.White.copy(alpha = 0.9f) else lerp(c, Color.White, 0.45f)
    val warn = alertColor(e)
    val leave = leaveText(e)
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(panelShape(11.dp))
            .background(bg)
            .then(if (warn != null) Modifier.border(3.dp, warn, panelShape(11.dp)) else Modifier)
            .clickable { onTap(e) }
            .padding(start = 4.dp, end = 6.dp, top = if (detail == 0) 3.dp else 6.dp, bottom = if (detail == 0) 3.dp else 6.dp)
    ) {
        if (!paper) {
            Box(Modifier.width(5.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(c))
        }
        Column(Modifier.padding(start = if (paper) 4.dp else 6.dp)) {
            Text(
                e.title, style = chalk(15.sp, title),
                maxLines = if (detail == 2) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
            )
            if (detail == 0) return@Column
            Text(timeText(e), style = body(12.sp, 700, sub), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (leave != null && detail == 1) Text(leave, style = body(12.sp, 900, title), maxLines = 1)
            if (detail == 1) return@Column
            if (e.location.isNotBlank()) {
                Text(
                    "at " + e.location.substringBefore(",").trim(),
                    style = body(12.sp, 700, if (paper) sub else look.panelMute),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (leave != null) Text(leave, style = body(12.sp, 900, title))
        }
    }
}

private val AlertRed = Color(0xFFFF2D2D)

private fun isReddish(c: Color) = c.red > 0.59f && c.red > c.green * 1.6f && c.red > c.blue * 1.6f

/** Border colour for an appointment whose drive is 15+ minutes slower than normal; blinks. Null when fine. */
@Composable
fun alertColor(e: Ev): Color? {
    val t = LocalTraffic.current ?: return null
    if (!t.engine.alert(e, t.prefs)) return null
    val off = LocalBlink.current
    // Red calendars blink white so the alert still stands out.
    return if (off) Color.Transparent else if (isReddish(Color(e.color))) Color.White else AlertRed
}

/** "Leave by 10:13am", or null. */
@Composable
fun leaveText(e: Ev): String? {
    val t = LocalTraffic.current ?: return null
    val a = t.engine.arrival(e) ?: return null
    if (!a.isAfter(LocalDateTime.now())) return null
    val d = t.engine.driveFor(e)
    val secs = when {
        t.engine.testing(t.prefs, e) && e.location.isNotBlank() && (d == null || d.delay < 900) -> (d?.secs ?: 1440) + 1080
        d != null -> d.secs
        else -> return null
    }
    val l = a.minusSeconds(secs.toLong()).minusMinutes(t.prefs.buffer.toLong())
    return "Leave by " + fmtT(l.toLocalTime())
}

/** "42 min drive (+18 min) · Leave by 10:13am", or null. */
@Composable
fun driveLine(e: Ev): String? {
    val t = LocalTraffic.current ?: return null
    val leave = leaveText(e) ?: return null
    val d = t.engine.driveFor(e)
    if (t.engine.testing(t.prefs, e) && (d == null || d.delay < 900)) {
        return "${mins((d?.secs ?: 1440) + 1080)} drive (+18 min) · test · $leave"
    }
    d ?: return null
    val extra = if (t.engine.alert(e, t.prefs)) " (+${mins(d.delay)})" else " with traffic"
    return "${mins(d.secs)} drive$extra · $leave"
}

/** Which colour is which calendar. */
@Composable
private fun ColorKey(cals: List<CalInfo>) {
    if (cals.isEmpty()) return
    val look = LocalLook.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (c in cals) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(Color(c.color)))
                Spacer(Modifier.width(6.dp))
                Text(c.name, style = body(14.sp, 800, look.ink))
            }
        }
    }
}

/** Tap an appointment: the details, with directions when it has a place. */
@Composable
private fun EventDialog(e: Ev, onClose: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close", style = body(16.sp, 800, Color(0xFF263C50))) } },
        dismissButton = {
            if (e.location.isNotBlank()) {
                TextButton(onClick = {
                    val u = Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=" + Uri.encode(e.location))
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                    }
                }) { Text("Directions", style = body(16.sp, 800, Color(0xFF263C50))) }
            }
        },
        title = { Text(e.title, style = chalk(26.sp, Color(0xFF2B2319))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(timeText(e).replace("–", " to "), style = body(22.sp, 900, Color(0xFF2B2319)))
                DriveDetails(e)
                Text(
                    e.date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())),
                    style = body(16.sp, 800, Color(0xFF5A4A35)),
                )
                if (e.location.isNotBlank()) Text(e.location, style = body(16.sp, 700, Color(0xFF2B2319)))
                if (e.notes.isNotBlank()) Text(e.notes.trim(), style = body(15.sp, 500, Color(0xFF5A4A35)))
            }
        },
    )
}

@Composable
private fun DinnerBox(d: LocalDate, onMeal: (LocalDate) -> Unit) {
    val look = LocalLook.current
    val dinner = LocalMeals.current.data.day(d).dinner
    Column(
        Modifier
            .fillMaxWidth()
            .clip(panelShape(11.dp))
            .background(look.panelSoft)
            .clickable { onMeal(d) }
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Text("Dinner", style = body(12.sp, 700, look.panelMute))
        Text(dinner.ifBlank { "+ add" }, style = chalk(15.sp, look.panelInk))
    }
}

@Composable
private fun ColumnScope.MonthGrid(start: LocalDate, days: Int, month: Int, today: LocalDate, events: Map<LocalDate, List<Ev>>) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until 7) {
            val n = start.plusDays(i.toLong()).format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
            Text(n, Modifier.weight(1f).padding(start = 6.dp), style = body(14.sp, 800, look.mute))
        }
    }
    for (r in 0 until days / 7) {
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (c in 0 until 7) {
                val d = start.plusDays((r * 7 + c).toLong())
                val now = d == today
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .alpha(if (d.monthValue == month) 1f else 0.45f)
                        .panel(12.dp, highlight = now)
                        .padding(6.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${d.dayOfMonth}", style = chalk(20.sp, if (now) look.accent else look.panelInk))
                        val evs = events[d].orEmpty()
                        for (e in evs.take(3)) {
                            Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(4.dp).fillMaxHeight().background(Color(e.color)))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    e.title + (e.start?.let { " " + fmtT(it) } ?: ""),
                                    style = body(13.sp, 700, look.panelInk),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (evs.size > 3) Text("+${evs.size - 3} more", style = body(12.sp, 800, look.panelMute))
                        val din = LocalMeals.current.data.day(d).dinner
                        if (din.isNotBlank()) {
                            Text("Dinner: $din", style = body(12.sp, 800, look.panelMute), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Bottom row: Tonight's dinner (25%) and Still today (75%). Stacked on narrow screens. */
@Composable
private fun TodayPanel(stack: Boolean, todays: List<Ev>, cal: CalState, onTap: (Ev) -> Unit, onMeal: (LocalDate) -> Unit) {
    if (stack) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            DinnerCard(Modifier.fillMaxWidth().heightIn(min = 100.dp), onMeal)
            StillTodayCard(Modifier.fillMaxWidth().heightIn(min = 120.dp), todays, cal, onTap, oneColumn = true)
        }
    } else {
        Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            DinnerCard(Modifier.weight(1f).fillMaxHeight(), onMeal)
            StillTodayCard(Modifier.weight(3f).fillMaxHeight(), todays, cal, onTap, oneColumn = false)
        }
    }
}

@Composable
private fun DinnerCard(modifier: Modifier, onMeal: (LocalDate) -> Unit) {
    val look = LocalLook.current
    val today = LocalDate.now()
    val m = LocalMeals.current.data.day(today)
    // Just lists today's meals. Plan meals by tapping a day's Dinner box.
    Column(modifier.panel().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Tonight’s dinner", style = body(14.sp, 800, look.panelMute))
        Spacer(Modifier.height(6.dp))
        Text(m.dinner.ifBlank { "Not planned yet" }, style = chalk(30.sp, look.panelInk), maxLines = 2, overflow = TextOverflow.Ellipsis)
        for (s in listOf("breakfast", "lunch")) {
            if (m.get(s).isNotBlank()) {
                Row(Modifier.padding(top = 4.dp)) {
                    Text(SLOT_LABEL[s] ?: s, Modifier.width(76.dp), style = body(14.sp, 800, look.panelMute))
                    Text(m.get(s), style = body(15.sp, 800, look.panelInk), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StillTodayCard(modifier: Modifier, todays: List<Ev>, cal: CalState, onTap: (Ev) -> Unit, oneColumn: Boolean) {
    val look = LocalLook.current
    val now = LocalTime.now()
    val left = todays.filter { ev -> val s = ev.start; s == null || !(ev.end ?: s).isBefore(now) }.take(6)
    Column(modifier.panel().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Still today", style = body(14.sp, 800, look.panelMute))
        Spacer(Modifier.height(4.dp))
        when {
            !cal.permission -> {
                Text(
                    if (cal.askedAndDenied) "Calendar access is turned off. Turn on Calendars for Fridge Board in its app settings."
                    else "Connect Google Calendar to see today’s appointments here.",
                    style = body(16.sp, 700, look.panelInk),
                )
                Spacer(Modifier.height(6.dp))
                SmallButton(if (cal.askedAndDenied) "Open app settings" else "Connect Google Calendar") {
                    if (cal.askedAndDenied) cal.openAppSettings() else cal.connect()
                }
            }
            left.isEmpty() -> Text("Nothing else on the calendar today.", style = body(16.sp, 700, look.panelMute))
            // A bounded height: this card can sit inside the board's own up-and-down scroll
            // (phone sideways, keyboard open, or the crash box showing), and a scroll inside
            // a scroll with no height limit closes the app.
            else -> Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                for (pair in left.chunked(if (oneColumn) 1 else 2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (e in pair) {
                            val warn = alertColor(e)
                            val line = driveLine(e)
                            Column(
                                Modifier
                                    .weight(1f)
                                    .then(if (warn != null) Modifier.border(3.dp, warn) else Modifier)
                                    .clickable { onTap(e) }
                                    .padding(vertical = 5.dp, horizontal = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(e.color)))
                                    Spacer(Modifier.width(8.dp))
                                    Text(e.title, style = body(16.sp, 800, look.panelInk), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Spacer(Modifier.width(8.dp))
                                    Text(e.start?.let { fmtT(it) } ?: "All day", style = body(16.sp, 800, look.panelMute))
                                }
                                if (line != null) {
                                    Text(
                                        line,
                                        style = body(13.sp, 800, if (warn != null) Color(0xFFFF6B5B) else look.accent),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 18.dp),
                                    )
                                }
                            }
                        }
                        if (pair.size == 1 && !oneColumn) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** A plain button in the board's accent colour. */
@Composable
fun SmallButton(label: String, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(
        Modifier
            .clip(panelShape(12.dp))
            .background(look.accent)
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(label, style = body(16.sp, 900, if (look.shadow) look.panel else Color.White))
    }
}

/** In the appointment details: when to leave and the drive, with a Check now button. */
@Composable
private fun DriveDetails(e: Ev) {
    val t = LocalTraffic.current ?: return
    if (e.location.isBlank() || e.start == null) return
    val scope = rememberCoroutineScope()
    val leave = leaveText(e)
    val d = t.engine.driveFor(e)
    val ink = Color(0xFF2B2319)
    val mute = Color(0xFF5A4A35)
    when {
        t.prefs.key.isBlank() || t.prefs.home.isBlank() ->
            Text("Add your home address and TomTom key in Settings to see when to leave.", style = body(15.sp, 700, mute))
        leave != null -> {
            Text(leave, style = body(24.sp, 900, if (t.engine.alert(e, t.prefs)) Color(0xFFC0392B) else ink))
            if (d != null) {
                val extra = if (d.delay >= 60) " (traffic adds ${mins(d.delay)})" else ""
                Text("${mins(d.secs)} drive with traffic$extra", style = body(17.sp, 800, ink))
                Text(
                    "From home to ${d.place.ifBlank { e.location }}" +
                        (if (t.prefs.buffer > 0) ", with a ${t.prefs.buffer} minute cushion" else "") + ".",
                    style = body(13.sp, 700, mute),
                )
            }
        }
        t.engine.arrival(e)?.isAfter(LocalDateTime.now()) == true ->
            Text("Checking the drive with traffic…", style = body(15.sp, 700, mute))
    }
    if (t.engine.arrival(e)?.isAfter(LocalDateTime.now()) == true && t.prefs.key.isNotBlank() && t.prefs.home.isNotBlank()) {
        LaunchedEffect(e.key) { if (d == null) t.engine.refresh(t.prefs, CalPrefs(), force = e) }
        TextButton(onClick = { scope.launch { t.engine.refresh(t.prefs, CalPrefs(), force = e) } }) {
            Text("Check traffic now", style = body(15.sp, 800, Color(0xFF263C50)))
        }
    }
}
