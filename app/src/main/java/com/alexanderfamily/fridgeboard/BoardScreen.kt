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
import java.time.DayOfWeek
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
fun BoardScreen(mode: String, onMode: (String) -> Unit) {
    val look = LocalLook.current
    val today = LocalDate.now()
    var cur by remember { mutableStateOf(today) }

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
        val shortHeight = when {
            mode == "month" -> 24.dp + 110.dp * rows
            rows > 1 -> 260.dp * rows + 8.dp * (rows - 1)
            else -> 340.dp
        }

        Column(
            Modifier
                .fillMaxSize()
                .then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier)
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
                    .then(if (short) Modifier.height(shortHeight) else Modifier.weight(1f))
                    .then(if (narrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            ) {
                Column(
                    Modifier
                        .fillMaxHeight()
                        .then(if (narrow) Modifier.width(minGrid) else Modifier.fillMaxWidth())
                ) {
                    if (mode == "month") {
                        MonthGrid(start, days, cur.monthValue, today)
                    } else {
                        for (r in 0 until rows) {
                            Row(
                                Modifier.weight(1f).fillMaxWidth().padding(bottom = if (r < rows - 1) 8.dp else 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (c in 0 until 7) {
                                    val d = start.plusDays((r * 7 + c).toLong())
                                    DayBox(d, d == today, showMonth = days > 7 || mode == "next7", big = rows == 1)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            TodayPanel(stack)
        }
    }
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
private fun RowScope.DayBox(d: LocalDate, isToday: Boolean, showMonth: Boolean, big: Boolean) {
    val look = LocalLook.current
    val tint = if (isToday) look.accent else look.panelMute
    Column(Modifier.weight(1f).fillMaxHeight().panel(16.dp, highlight = isToday).padding(6.dp)) {
        Column(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 6.dp)) {
            val dn = d.format(DateTimeFormatter.ofPattern(if (showMonth) "EEE MMM" else "EEE", Locale.getDefault()))
            Text(dn, style = body(13.sp, 800, tint))
            Text("${d.dayOfMonth}", style = chalk(if (big) 30.sp else 24.sp, if (isToday) look.accent else look.panelInk))
        }
        Spacer(Modifier.weight(1f))
        DinnerBox()
    }
}

@Composable
private fun DinnerBox() {
    val look = LocalLook.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(panelShape(11.dp))
            .background(look.panelSoft)
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Text("Dinner", style = body(12.sp, 700, look.panelMute))
        Text("+ add", style = chalk(15.sp, look.panelInk))
    }
}

@Composable
private fun ColumnScope.MonthGrid(start: LocalDate, days: Int, month: Int, today: LocalDate) {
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
                    Text("${d.dayOfMonth}", style = chalk(20.sp, if (now) look.accent else look.panelInk))
                }
            }
        }
    }
}

/** Bottom row: Tonight's dinner (25%) and Still today (75%). Stacked on narrow screens. */
@Composable
private fun TodayPanel(stack: Boolean) {
    if (stack) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            DinnerCard(Modifier.fillMaxWidth().heightIn(min = 100.dp))
            StillTodayCard(Modifier.fillMaxWidth().heightIn(min = 120.dp))
        }
    } else {
        Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            DinnerCard(Modifier.weight(1f).fillMaxHeight())
            StillTodayCard(Modifier.weight(3f).fillMaxHeight())
        }
    }
}

@Composable
private fun DinnerCard(modifier: Modifier) {
    val look = LocalLook.current
    Column(modifier.panel().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Tonight’s dinner", style = body(14.sp, 800, look.panelMute))
        Spacer(Modifier.height(6.dp))
        Text("Not planned yet", style = chalk(30.sp, look.panelInk))
    }
}

@Composable
private fun StillTodayCard(modifier: Modifier) {
    val look = LocalLook.current
    Column(modifier.panel().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Still today", style = body(14.sp, 800, look.panelMute))
        Spacer(Modifier.height(6.dp))
        Text(
            "Your Google Calendar appointments will show here once it’s connected in a coming update.",
            style = body(16.sp, 700, look.panelInk),
        )
    }
}
