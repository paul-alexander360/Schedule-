package com.alexanderfamily.fridgeboard

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val Ink = Color(0xFF2B2319)
private val Mute = Color(0xFF5A4A35)
private val Blue = Color(0xFF263C50)
private val Red = Color(0xFFC0392B)

private fun wkStart(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
private fun shortDate(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
private fun range(s: LocalDate) = "${shortDate(s)} – ${shortDate(s.plusDays(6))}"
private const val LEFT = " (leftovers)"

@Composable
private fun dialogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Ink, unfocusedTextColor = Ink,
    focusedBorderColor = Blue, unfocusedBorderColor = Mute,
    focusedLabelColor = Blue, unfocusedLabelColor = Mute, cursorColor = Blue,
)

@Composable
private fun Chip(label: String, on: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        style = body(15.sp, 800, if (on) Color.White else Ink),
        modifier = Modifier
            .background(if (on) Blue else Color(0xFFEFE6D4), panelShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** Tap a dinner box or Tonight's dinner: plan the day's meals. */
@Composable
fun MealDialog(date: LocalDate, onClose: () -> Unit) {
    val ms = LocalMeals.current
    val m = ms.data.day(date)
    val text = remember(date) { mutableStateListOf(m.breakfast, m.lunch, m.dinner) }
    var showSlot by remember(date) { mutableStateOf(setOf("dinner") + SLOTS.filter { m.get(it).isNotBlank() }) }
    var active by remember(date) { mutableStateOf(2) }
    val oldLeft = if (m.dinner.isNotBlank()) m.dinner + LEFT else ""
    val also = remember(date) {
        mutableStateListOf<LocalDate>().apply {
            if (oldLeft.isNotEmpty()) for (i in 1..6) date.plusDays(i.toLong()).let { if (ms.data.day(it).dinner == oldLeft) add(it) }
        }
    }

    fun save() {
        var d = ms.data
        var nm = DayMeals()
        SLOTS.forEachIndexed { i, s -> nm = nm.with(s, text[i]) }
        d = d.withDay(date, nm)
        val newLeft = if (nm.dinner.isNotBlank() && !nm.dinner.endsWith(LEFT)) nm.dinner + LEFT else ""
        for (i in 1..6) {
            val x = date.plusDays(i.toLong())
            val xm = d.day(x)
            if (x in also && newLeft.isNotEmpty()) {
                if (xm.dinner != newLeft) d = d.withDay(x, xm.copy(dinner = newLeft))
            } else if (oldLeft.isNotEmpty() && xm.dinner == oldLeft) {
                d = d.withDay(x, xm.copy(dinner = ""))
            }
        }
        ms.set(d.withAutoRecipes())
        onClose()
    }

    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = { save() }) { Text("Save", style = body(16.sp, 900, Blue)) } },
        dismissButton = {
            Row {
                if (!m.isEmpty()) {
                    TextButton(onClick = { ms.set(ms.data.withDay(date, DayMeals())); onClose() }) {
                        Text("Delete meals", style = body(16.sp, 800, Red))
                    }
                }
                TextButton(onClick = onClose) { Text("Cancel", style = body(16.sp, 800, Mute)) }
            }
        },
        title = {
            Text("Meals · " + date.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault())), style = chalk(24.sp, Ink))
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SLOTS.forEachIndexed { i, s ->
                    if (s in showSlot) {
                        OutlinedTextField(
                            value = text[i],
                            onValueChange = { text[i] = it },
                            singleLine = true,
                            label = { Text(SLOT_LABEL[s] ?: s) },
                            placeholder = { if (s == "dinner") Text("Tacos") },
                            textStyle = body(18.sp, 800, Ink),
                            colors = dialogFieldColors(),
                            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) active = i },
                        )
                    }
                }
                val missing = SLOTS.filter { it !in showSlot }
                if (missing.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (s in missing) Chip("+ ${SLOT_LABEL[s]}") { showSlot = showSlot + s; active = SLOTS.indexOf(s) }
                    }
                }
                val q = text[active].trim().lowercase()
                val sug = ms.data.names().filter { it.lowercase() != q && (q.isEmpty() || it.lowercase().contains(q)) }.take(8)
                if (sug.isNotEmpty()) {
                    Text("Saved meals", style = body(14.sp, 800, Mute))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in sug) Chip(n) { text[active] = n }
                    }
                }
                Text("Making extra? Also eat this dinner on", style = body(14.sp, 800, Mute))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 1..6) {
                        val x = date.plusDays(i.toLong())
                        val on = x in also
                        Chip(x.format(DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())), on) {
                            if (on) also.remove(x) else also.add(x)
                        }
                    }
                }
            }
        },
    )
}

/** Meals page: a week of breakfast, lunch and dinner. */
@Composable
fun MealsScreen() {
    val look = LocalLook.current
    val ms = LocalMeals.current
    val today = LocalDate.now()
    var week by remember { mutableStateOf(wkStart(today)) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = maxWidth < 700.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Meal plan · ${range(week)}", style = body(if (narrow) 22.sp else 28.sp, 900, look.ink))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                NavBar(
                    items = listOf("‹", "This week", "›", "Copy last week", "Suggest a week"),
                    selected = -1,
                    thickBefore = 3,
                    onClick = { i ->
                        when (i) {
                            0 -> week = week.minusWeeks(1)
                            1 -> week = wkStart(today)
                            2 -> week = week.plusWeeks(1)
                            3 -> ms.set(copyLastWeek(ms.data, week))
                            4 -> ms.set(suggestWeek(ms.data, week))
                        }
                    },
                )
            }
            for (i in 0 until 7) {
                val d = week.plusDays(i.toLong())
                val isToday = d == today
                val dm = ms.data.day(d)
                val label: @Composable () -> Unit = {
                    Column(Modifier.width(96.dp)) {
                        Text(d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())), style = body(17.sp, 900, look.panelInk))
                        Text(shortDate(d), style = body(13.sp, 700, look.panelMute))
                    }
                }
                Column(Modifier.widthIn(max = 1100.dp).fillMaxWidth().panel(16.dp, highlight = isToday).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (narrow) {
                        label()
                        for (s in SLOTS) MealField(d, s, dm.get(s), Modifier.fillMaxWidth())
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            label()
                            for (s in SLOTS) MealField(d, s, dm.get(s), Modifier.weight(1f))
                        }
                    }
                }
            }
            Text(
                "A meal you plan twice is saved to Recipes automatically. Add its ingredients there.",
                style = body(15.sp, 700, look.mute),
            )
        }
    }
}

/**
 * One meal box on the Meals page. Saves when you leave the box or tap Done.
 * While the box is in use, saved recipes and meals show underneath as buttons to tap.
 */
@Composable
private fun MealField(d: LocalDate, slot: String, value: String, modifier: Modifier) {
    val look = LocalLook.current
    val ms = LocalMeals.current
    var text by remember(d, slot, value) { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    fun commit(v: String = text) {
        if (v.trim() != value) ms.set(ms.data.withDay(d, ms.data.day(d).with(slot, v)).withAutoRecipes())
    }
    Column(modifier) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            label = { Text(SLOT_LABEL[slot] ?: slot) },
            textStyle = body(17.sp, 800, look.panelInk),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = look.panelInk, unfocusedTextColor = look.panelInk,
                focusedBorderColor = look.accent, unfocusedBorderColor = look.navLine,
                focusedLabelColor = look.accent, unfocusedLabelColor = look.panelMute, cursorColor = look.accent,
            ),
            modifier = Modifier.fillMaxWidth().onFocusChanged {
                if (focused && !it.isFocused) commit()
                focused = it.isFocused
            },
        )
        if (focused) {
            val q = text.trim().lowercase()
            val sug = ms.data.names().filter { it.lowercase() != q && (q.isEmpty() || it.lowercase().contains(q)) }.take(12)
            if (sug.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (n in sug) Chip(n) { text = n; commit(n) }
                }
            }
        }
    }
}

private fun copyLastWeek(d0: MealData, week: LocalDate): MealData {
    var d = d0
    for (i in 0 until 7) {
        val a = d.day(week.plusDays(i - 7L))
        val bd = week.plusDays(i.toLong())
        var b = d.day(bd)
        for (s in SLOTS) if (a.get(s).isNotBlank() && b.get(s).isBlank()) b = b.with(s, a.get(s))
        d = d.withDay(bd, b)
    }
    return d.withAutoRecipes()
}

/** Fills empty slots from the family's usual meals, avoiding repeats in the week. */
private fun suggestWeek(d0: MealData, week: LocalDate): MealData {
    val counts = d0.counts().values
    val pool = SLOTS.associateWith { s -> counts.filter { s in it.slots }.map { it.name }.toMutableList() }
    for (r in d0.recipes.values) {
        if (SLOTS.none { s -> pool[s]!!.any { MealData.rnorm(it) == MealData.rnorm(r.name) } }) pool["dinner"]!!.add(r.name)
    }
    val used = SLOTS.associateWith { mutableListOf<String>() }
    var d = d0
    for (i in 0 until 7) {
        val day = week.plusDays(i.toLong())
        var m = d.day(day)
        for (s in SLOTS) {
            if (m.get(s).isNotBlank()) { used[s]!!.add(m.get(s)); continue }
            val p = pool[s]!!
            if (p.isEmpty()) continue
            val fresh = p.filter { it !in used[s]!! }
            val v = (fresh.ifEmpty { p }).random()
            m = m.with(s, v)
            used[s]!!.add(v)
        }
        d = d.withDay(day, m)
    }
    return d
}

/** Recipes page: cards for every saved meal, with a bar for adding and searching. */
@Composable
fun RecipesScreen() {
    val look = LocalLook.current
    val ms = LocalMeals.current
    var open by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // Results filter as you type; Search (button or keyboard key) puts the keyboard away so they show.
    fun runSearch() {
        keyboard?.hide()
        focusManager.clearFocus()
    }
    val counts = ms.data.counts()
    val all = ms.data.recipes.entries.sortedBy { it.value.name.lowercase() }
    val q = query.trim()
    // Search matches the name or any ingredient.
    val list = if (!searching || q.isEmpty()) all else all.filter {
        it.value.name.contains(q, ignoreCase = true) || it.value.ingredients.contains(q, ignoreCase = true)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val perRow = maxOf(1, ((maxWidth - 48.dp) / 300.dp).toInt())
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Recipes", style = body(28.sp, 900, look.ink))
            // Recipe tools. Add new buttons to the end of this list as features arrive.
            NavBar(items = listOf("+ Recipe", "Search"), selected = if (searching) 1 else -1, thickBefore = -1, onClick = { i ->
                when (i) {
                    0 -> creating = true
                    1 -> {
                        searching = !searching
                        if (!searching) query = ""
                    }
                }
            })
            if (searching) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Search by name or ingredient", style = body(16.sp, 700, look.mute)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            TextButton(onClick = { query = "" }) { Text("Clear", style = body(14.sp, 800, look.mute)) }
                        }
                    },
                    textStyle = body(18.sp, 800, look.ink),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = look.ink, unfocusedTextColor = look.ink,
                        focusedBorderColor = look.ink, unfocusedBorderColor = look.mute, cursorColor = look.ink,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }, onDone = { runSearch() }),
                    modifier = Modifier.widthIn(max = 520.dp).weight(1f, fill = false).fillMaxWidth().focusRequester(focus),
                )
                SmallButton("Search") { runSearch() }
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
                if (q.isNotEmpty() && list.isNotEmpty()) {
                    Text(
                        "${list.size} recipe${if (list.size == 1) "" else "s"} with “$q” in the name or ingredients",
                        style = body(16.sp, 800, look.ink),
                    )
                }
            }
            if (all.isEmpty()) {
                Text(
                    "No recipes yet. Plan a meal twice and it’s saved here automatically, or add one now.",
                    style = body(16.sp, 700, look.mute),
                )
            } else if (list.isEmpty()) {
                Text("No recipes match “$q”.", style = body(16.sp, 700, look.mute))
            }
            for (row in list.chunked(perRow)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    for ((id, r) in row) {
                        val n = counts[MealData.rnorm(r.name)]?.times ?: 0
                        val ing = r.ingredients.lines().count { it.isNotBlank() }
                        Column(
                            Modifier.weight(1f).heightIn(min = 120.dp).panel().clickable { open = id }.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(r.name, style = chalk(22.sp, look.panelInk), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (r.auto) Tag("Saved automatically", Color(0xFF2F6FDE))
                                if (ing > 0) Tag("$ing ingredient${if (ing > 1) "s" else ""}", Color(0xFF1F9D6B))
                                else Tag("Add ingredients", Color(0xFFE8452C))
                                if (r.url.isNotBlank()) Tag("Web page", Color(0xFF8E5BD0))
                            }
                            Text("Planned $n time${if (n == 1) "" else "s"}", style = body(14.sp, 700, look.panelMute))
                        }
                    }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    val id = open
    if (id != null) {
        ms.data.recipes[id]?.let { RecipeDialog(id, it) { open = null } } ?: run { open = null }
    }
    if (creating) RecipeDialog(null, Recipe("")) { creating = false }
}

@Composable
private fun Tag(text: String, c: Color) {
    Text(
        text,
        style = body(13.sp, 800, c),
        modifier = Modifier.border(1.dp, c, panelShape(99.dp)).padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

/** A boxed button for the recipe editor: filled blue, or blue outline. */
@Composable
private fun BoxButton(label: String, filled: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .clip(shape)
            .background(if (filled) (if (enabled) Blue else Mute) else Color.Transparent)
            .border(2.dp, if (enabled) Blue else Mute, shape)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = body(15.sp, 900, if (filled) Color.White else Blue))
    }
}

/**
 * Edit a recipe: name, web page link and ingredients, one per line.
 * Closes only with Save or Cancel (or Delete): tapping outside to hide the keyboard keeps it open.
 * The buttons sit at the top so the keyboard never covers them.
 */
@Composable
fun RecipeDialog(id: String?, r: Recipe, autoFetch: Boolean = false, onClose: () -> Unit) {
    val ms = LocalMeals.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(id) { mutableStateOf(r.name) }
    var url by remember(id) { mutableStateOf(r.url) }
    var ing by remember(id) { mutableStateOf(r.ingredients) }
    var loading by remember(id) { mutableStateOf(false) }
    var note by remember(id) { mutableStateOf<String?>(null) }
    var undo by remember(id) { mutableStateOf<String?>(null) } // ingredients before an import replaced them
    var pageName by remember(id) { mutableStateOf<String?>(null) } // the page's own name, when it differs from ours

    fun save() {
        val nm = name.trim()
        if (nm.isEmpty()) {
            note = "Give the recipe a name first."
            return
        }
        var d = ms.data
        // Renaming a recipe renames it in the meal plan too.
        if (id != null && r.name.isNotBlank() && MealData.rnorm(r.name) != MealData.rnorm(nm)) {
            for ((day, m) in d.meals) {
                var x = m
                for (s in SLOTS) if (MealData.rnorm(x.get(s)) == MealData.rnorm(r.name)) x = x.with(s, nm)
                if (x != m) d = d.withDay(day, x)
            }
        }
        val key = id ?: d.recipeBy(nm)?.first ?: MealData.rid(nm)
        val auto = r.auto && ing.isBlank()
        val link = RecipeImport.normalize(url)
        d = d.copy(recipes = d.recipes + (key to Recipe(nm, ing.trim(), auto, if (r.added > 0) r.added else System.currentTimeMillis(), link)))
        ms.set(d)
        onClose()
    }

    fun fetchFromPage() {
        if (url.isBlank() || loading) return
        loading = true
        note = null
        scope.launch {
            try {
                val w = RecipeImport.fetch(ctx, url) { note = it }
                val old = ing
                ing = w.ingredients.joinToString("\n")
                undo = if (old.isNotBlank() && old.trim() != ing.trim()) old else null
                if (name.isBlank() && w.name.isNotBlank()) name = w.name
                // The page calls it something else: offer its name, but keep ours unless asked.
                pageName = w.name.takeIf { it.isNotBlank() && MealData.rnorm(it) != MealData.rnorm(name) }
                val n = w.ingredients.size
                note = "Got $n ingredient${if (n == 1) "" else "s"} from the page." + if (undo != null) " The old list was replaced." else ""
            } catch (e: RecipeImport.Problem) {
                note = e.message
            } catch (e: Exception) {
                Log.w("FridgeBoard", "Recipe import failed", e)
                note = "Couldn’t read that page."
            } finally {
                loading = false
            }
        }
    }

    // A link shared from Chrome opens a new recipe and reads the page right away.
    LaunchedEffect(id, autoFetch) { if (autoFetch && url.isNotBlank()) fetchFromPage() }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = AlertDialogDefaults.containerColor,
            modifier = Modifier.padding(16.dp).widthIn(max = 640.dp).fillMaxWidth().imePadding(),
        ) {
            Column(Modifier.padding(start = 24.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (id == null) "New recipe" else r.name, style = chalk(24.sp, Ink),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClose) { Text("Cancel", style = body(16.sp, 800, Mute)) }
                    TextButton(onClick = { save() }) { Text("Save", style = body(16.sp, 900, Blue)) }
                }
                Column(
                    Modifier.padding(end = 8.dp, top = 8.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (r.auto) Text("Saved automatically because you’ve planned it more than once.", style = body(14.sp, 700, Mute))
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text("Name") }, textStyle = body(18.sp, 800, Ink), colors = dialogFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    pageName?.let { pn ->
                        Surface(shape = RoundedCornerShape(12.dp), color = Blue.copy(alpha = 0.10f), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("The page calls it “$pn”. Change the name to that?", style = body(15.sp, 800, Ink))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    BoxButton("Use page name", filled = true) { name = pn; pageName = null }
                                    BoxButton("Keep mine") { pageName = null }
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = url, onValueChange = { url = it }, singleLine = true,
                        label = { Text("Recipe web page (link)") },
                        placeholder = { Text("https://…") },
                        textStyle = body(16.sp, 700, Ink), colors = dialogFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (url.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BoxButton(if (loading) "Getting ingredients…" else "Get ingredients", filled = true, enabled = !loading) { fetchFromPage() }
                            BoxButton("Open page") {
                                try {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(RecipeImport.normalize(url))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (e: Exception) {
                                    note = "No app on this tablet can open that link."
                                }
                            }
                        }
                    }
                    note?.let { msg ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(msg, style = body(14.sp, 800, Mute), modifier = Modifier.weight(1f, fill = false))
                            val u = undo
                            if (u != null) {
                                TextButton(onClick = { ing = u; undo = null; note = "Put the old list back." }) {
                                    Text("Undo", style = body(14.sp, 900, Blue))
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = ing, onValueChange = { ing = it },
                        label = { Text("Ingredients, one per line") },
                        placeholder = { Text("1 lb ground beef\n8 tortillas\n2 cups shredded cheese") },
                        textStyle = body(16.sp, 700, Ink), colors = dialogFieldColors(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
                    )
                    Text(
                        "Start a line with an amount (“2 cups rice”) so the shopping list can add them up later.",
                        style = body(13.sp, 700, Mute),
                    )
                    if (id != null) {
                        TextButton(onClick = {
                            val d = ms.data
                            ms.set(d.copy(recipes = d.recipes - id, noAuto = d.noAuto + MealData.rnorm(r.name)))
                            onClose()
                        }) { Text("Delete recipe", style = body(16.sp, 800, Red)) }
                    }
                }
            }
        }
    }
}
