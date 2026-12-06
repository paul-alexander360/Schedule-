package com.alexanderfamily.fridgeboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Adds up the week's ingredients from the recipes of the planned meals. */
object Shop {
    private val SECTIONS = listOf(
        "Pantry" to Regex("sauce|paste|canned|broth|stock|black pepper|powder|dried|flakes"),
        "Produce" to Regex("onion|garlic|tomato|lettuce|apple|banana|potato|carrot|pepper|lemon|lime|cilantro|parsley|basil|spinach|avocado|berr|celery|cucumber|mushroom|broccoli|zucchini|corn|fruit|grape|orange|ginger|kale|cabbage|squash|green bean|scallion|herb"),
        "Meat & fish" to Regex("beef|chicken|pork|turkey|sausage|bacon|ham|steak|fish|salmon|shrimp|tuna|cod|lamb|meatball|hot dog"),
        "Dairy & eggs" to Regex("milk|cheese|butter|egg|yogurt|yoghurt|cream|parmesan|mozzarella|cheddar"),
        "Bakery" to Regex("bread|tortilla|bun|bagel|roll|pita|naan|muffin|croissant"),
        "Frozen" to Regex("frozen|ice cream"),
        "Pantry" to Regex("rice|pasta|noodle|spaghetti|flour|sugar|oil|vinegar|bean|spice|salt|cumin|paprika|oregano|cereal|oat|syrup|honey|ketchup|mustard|mayo|salsa|can|jar|peanut|nut|chip|cracker|soup|lentil|baking|vanilla|chocolate"),
    )
    val ORDER = listOf("Pantry", "Produce", "Meat & fish", "Dairy & eggs", "Bakery", "Frozen", "Other")

    fun section(t: String): String {
        val l = t.lowercase()
        return SECTIONS.firstOrNull { it.second.containsMatchIn(l) }?.first ?: "Other"
    }

    private val FR = mapOf("½" to .5, "¼" to .25, "¾" to .75, "⅓" to 1.0 / 3, "⅔" to 2.0 / 3)
    private val UNIT = Regex(
        "^(cups?|c|tbsps?|tablespoons?|tsps?|teaspoons?|lbs?|pounds?|oz|ounces?|g|grams?|kg|ml|l|liters?|litres?|cans?|jars?|" +
            "packages?|pkgs?|bags?|boxes?|bottles?|cloves?|bunch(?:es)?|heads?|dozen|slices?|sticks?)\\.?$",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT = Regex("^((?:\\d+\\s+)?\\d*[./]?\\d+|[½¼¾⅓⅔]|\\d+\\s*[½¼¾⅓⅔])\\s+(.*)$")

    private fun num(s: String): Double? {
        var t = 0.0
        for (p in s.trim().split(Regex("\\s+"))) {
            t += FR[p] ?: if (p.contains("/")) {
                val (a, b) = p.split("/").map { it.toDoubleOrNull() ?: return null }
                if (b == 0.0) return null
                a / b
            } else p.toDoubleOrNull() ?: return null
        }
        return t
    }

    data class Line(val q: Double?, val unit: String, val item: String)

    fun parse(raw: String): Line? {
        val line = raw.trimStart('-', '*', '•', ' ').trim()
        if (line.isEmpty()) return null
        val m = AMOUNT.find(line) ?: return Line(null, "", line)
        val q = num(m.groupValues[1].replace(Regex("(\\d)([½¼¾⅓⅔])"), "$1 $2"))
        var rest = m.groupValues[2].trim()
        var u = ""
        val w = rest.split(Regex("\\s+"))
        if (w.size > 1 && UNIT.matches(w[0])) {
            u = w[0].lowercase().trimEnd('.')
            rest = w.drop(1).joinToString(" ").replace(Regex("^of\\s+", RegexOption.IGNORE_CASE), "")
        }
        return Line(q, u, rest)
    }

    private fun normU(u: String) = when {
        Regex("^(tablespoons?|tbsps?)$").matches(u) -> "tbsp"
        Regex("^(teaspoons?|tsps?)$").matches(u) -> "tsp"
        Regex("^(pounds?|lbs?)$").matches(u) -> "lb"
        Regex("^ounces?$").matches(u) -> "oz"
        Regex("^(cups?|c)$").matches(u) -> "cup"
        Regex("^grams?$").matches(u) -> "g"
        else -> u.removeSuffix("s")
    }

    fun keyOf(t: String): String {
        val k = t.lowercase().replace(Regex("\\(.*?\\)"), "").replace(Regex(",.*$"), "")
            .replace(Regex("[^a-z ]"), "").trim()
        return when {
            k.endsWith("oes") -> k.dropLast(2)
            k.endsWith("es") || k.endsWith("s") -> k.removeSuffix("es").removeSuffix("s")
            else -> k
        }.ifEmpty { t.lowercase() }
    }

    fun fq(n: Double): String {
        val w = floor(n).toInt()
        val f = n - w
        val frac = listOf(.25 to "¼", .5 to "½", .75 to "¾", 1.0 / 3 to "⅓", 2.0 / 3 to "⅔").firstOrNull { abs(it.first - f) < .02 }
        return when {
            f < .02 -> "$w"
            frac != null -> (if (w > 0) "$w" else "") + frac.second
            else -> "${(n * 100).roundToInt() / 100.0}"
        }
    }

    class Item(val key: String, val item: String, val section: String) {
        val q = linkedMapOf<String, Double>()
        val forMeals = linkedSetOf<String>()
        fun label(): String {
            val amt = q.entries.joinToString(" + ") { (u, v) -> fq(v) + if (u.isNotEmpty()) " $u" else "" }
            return (if (amt.isNotEmpty()) "$amt " else "") + item
        }
    }

    class Result(val items: List<Item>, val from: Map<String, Int>, val missing: List<String>)

    fun build(d: MealData, week: LocalDate): Result {
        val items = linkedMapOf<String, Item>()
        val from = linkedMapOf<String, Int>()
        val missing = linkedSetOf<String>()
        for (i in 0 until 7) {
            val m = d.day(week.plusDays(i.toLong()))
            for (s in SLOTS) {
                val name = m.get(s).trim()
                if (!MealData.isRealMeal(name)) continue
                from[name] = (from[name] ?: 0) + 1
                val r = d.recipeBy(name)?.second
                val lines = r?.ingredients?.lines()?.filter { it.isNotBlank() }.orEmpty()
                if (r == null || lines.isEmpty()) { missing += name; continue }
                for (l in lines) {
                    val p = parse(l) ?: continue
                    val key = keyOf(p.item)
                    val item = items.getOrPut(key) { Item(key, p.item, section(p.item)) }
                    item.forMeals += r.name
                    if (p.q != null) {
                        val u = normU(p.unit)
                        item.q[u] = (item.q[u] ?: 0.0) + p.q
                    }
                }
            }
        }
        return Result(items.values.toList(), from, missing.toList())
    }
}

private fun wkStart(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

private class Row2(val key: String?, val extraId: String?, val section: String, val text: String, val sub: String, val costco: Boolean)

/** Shopping page: Costco and grocery store lists for a week of meals. */
@Composable
fun ShoppingScreen(onRecipe: (String) -> Unit) {
    val look = LocalLook.current
    val ms = LocalMeals.current
    val ctx = LocalContext.current
    var week by remember { mutableStateOf(wkStart(LocalDate.now())) }
    var newItem by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var keepMissing by remember { mutableStateOf(false) }
    val d = ms.data
    val sw = d.shop[week] ?: ShopWeek()
    val res = Shop.build(d, week)
    val removedCount = res.items.count { it.key in sw.removed }
    val rows = res.items.filter { it.key !in sw.removed }.map { Row2(it.key, null, it.section, it.label(), it.forMeals.joinToString(", "), it.key in sw.costco) } +
        sw.extras.map { Row2(null, it.id, Shop.section(it.text), it.text, "", it.costco) }
    fun listText(): String {
        fun lines(c: Boolean) = rows.filter { it.costco == c }.sortedBy { it.text.lowercase() }.map { "- " + it.text }
        val parts = mutableListOf<String>()
        if (rows.any { it.costco }) parts += listOf("Costco") + lines(true) + listOf("")
        parts += listOf("Grocery store") + lines(false)
        return parts.joinToString("\n")
    }
    fun setWeek(w: ShopWeek) = ms.set(d.copy(shop = d.shop + (week to w)))
    val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())

    if (showQr) QrDialog(listText()) { showQr = false }
    if (keepMissing) {
        AlertDialog(
            onDismissRequest = { keepMissing = false },
            confirmButton = {
                TextButton(onClick = {
                    keepMissing = false
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.keep")))
                    } catch (_: Exception) {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.keep")))
                    }
                }) { Text("Get Google Keep", style = body(16.sp, 800, Color(0xFF263C50))) }
            },
            dismissButton = { TextButton(onClick = { keepMissing = false }) { Text("Not now", style = body(16.sp, 800, Color(0xFF263C50))) } },
            title = { Text("Google Keep isn’t on this device", style = body(22.sp, 900, Color(0xFF2B2319))) },
            text = {
                Text(
                    "Install Google Keep here and sign in with the same Google account as your phone. Then Send to Keep puts the list on your phone.",
                    style = body(15.sp, 700, Color(0xFF5A4A35)),
                )
            },
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Shopping · ${week.format(fmt)} – ${week.plusDays(6).format(fmt)}", style = body(26.sp, 900, look.ink))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            NavBar(
                items = listOf("‹", "This week", "›", "Send to Keep", "QR code", "Share", if (copied) "Copied" else "Copy lists"),
                selected = -1,
                thickBefore = 3,
                onClick = { i ->
                    copied = false
                    when (i) {
                        0 -> week = week.minusWeeks(1)
                        1 -> week = wkStart(LocalDate.now())
                        2 -> week = week.plusWeeks(1)
                        3 -> {
                            // Google Keep on this tablet, signed in to the same Google account, syncs the note to the phone.
                            val keep = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .setPackage("com.google.android.keep")
                                .putExtra(Intent.EXTRA_SUBJECT, "Shopping list · " + week.format(fmt))
                                .putExtra(Intent.EXTRA_TEXT, listText())
                            try {
                                ctx.startActivity(keep)
                            } catch (_: Exception) {
                                keepMissing = true
                            }
                        }
                        4 -> showQr = true
                        5 -> {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, "Shopping list")
                                .putExtra(Intent.EXTRA_TEXT, listText())
                            try {
                                ctx.startActivity(Intent.createChooser(send, "Share the shopping list"))
                            } catch (_: Exception) {
                            }
                        }
                        6 -> {
                            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                .setPrimaryClip(ClipData.newPlainText("Shopping list", listText()))
                            copied = true
                        }
                    }
                },
            )
        }
        if (res.from.isEmpty()) {
            Text("No meals planned this week yet. Plan them on the Meals page.", style = body(16.sp, 700, look.mute))
        } else {
            Text(
                "For: " + res.from.entries.joinToString(", ") { (n, c) -> if (c > 1) "$n ×$c" else n },
                style = body(15.sp, 700, look.mute),
            )
        }
        if (res.missing.isNotEmpty()) {
            Column(Modifier.widthIn(max = 800.dp).fillMaxWidth().panel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No ingredients saved yet for these. Tap one to add them:", style = body(15.sp, 800, look.panelInk))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in res.missing) SmallButton(n) { onRecipe(n) }
                }
            }
        }
        for (costco in listOf(true, false)) {
            Column(Modifier.widthIn(max = 800.dp).fillMaxWidth().panel().padding(16.dp)) {
                Text(if (costco) "Costco" else "Grocery store", style = body(24.sp, 900, look.panelInk))
                val mine = rows.filter { it.costco == costco }
                if (mine.isEmpty()) {
                    Text(
                        if (costco) "Tick Costco on an item to move it here." else "Nothing on this list.",
                        style = body(15.sp, 700, look.panelMute),
                    )
                }
                for (sec in Shop.ORDER) {
                    val g = mine.filter { it.section == sec }.sortedBy { it.text.lowercase() }
                    if (g.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(sec, style = body(14.sp, 800, look.panelMute))
                    }
                    for (r in g) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.text, style = body(17.sp, 800, look.panelInk))
                                if (r.sub.isNotEmpty()) Text(r.sub, style = body(13.sp, 700, look.panelMute))
                            }
                            Row(
                                Modifier.clickable {
                                    if (r.extraId != null) setWeek(sw.copy(extras = sw.extras.filter { it.id != r.extraId }))
                                    else if (r.key != null) setWeek(sw.copy(removed = sw.removed + r.key))
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = false, onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(uncheckedColor = Color(0xFFFF9B8A)),
                                )
                                Text("Remove", style = body(14.sp, 800, Color(0xFFFF9B8A)), modifier = Modifier.padding(end = 10.dp))
                            }
                            Row(
                                Modifier.clickable {
                                    if (r.extraId != null) {
                                        setWeek(sw.copy(extras = sw.extras.map { if (it.id == r.extraId) it.copy(costco = !it.costco) else it }))
                                    } else if (r.key != null) {
                                        setWeek(sw.copy(costco = if (r.costco) sw.costco - r.key else sw.costco + r.key))
                                    }
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = r.costco, onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(checkedColor = look.accent, uncheckedColor = look.panelMute),
                                )
                                Text("Costco", style = body(14.sp, 800, look.panelMute), modifier = Modifier.padding(end = 6.dp))
                            }
                        }
                    }
                }
                if (!costco) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newItem, onValueChange = { newItem = it }, singleLine = true,
                            label = { Text("Add an item: milk, paper towels…") },
                            textStyle = body(17.sp, 700, look.panelInk),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = look.panelInk, unfocusedTextColor = look.panelInk,
                                focusedBorderColor = look.accent, unfocusedBorderColor = look.navLine,
                                focusedLabelColor = look.accent, unfocusedLabelColor = look.panelMute, cursorColor = look.accent,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        SmallButton("Add") {
                            val v = newItem.trim()
                            if (v.isNotEmpty()) {
                                setWeek(sw.copy(extras = sw.extras + Extra(System.currentTimeMillis().toString(36), v)))
                                newItem = ""
                            }
                        }
                    }
                    if (removedCount > 0) {
                        Spacer(Modifier.height(12.dp))
                        SmallButton("Bring back $removedCount removed item${if (removedCount == 1) "" else "s"}") {
                            setWeek(sw.copy(removed = emptySet()))
                        }
                    }
                }
            }
        }
    }
}

/** A QR code of the list. Point the phone's camera at it to get the list on the phone. */
@Composable
private fun QrDialog(text: String, onClose: () -> Unit) {
    val img = remember(text) { qrBitmap(text) }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Done", style = body(16.sp, 800, Color(0xFF263C50))) } },
        title = { Text("Scan with your phone", style = body(22.sp, 900, Color(0xFF2B2319))) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (img != null) {
                    Image(img, contentDescription = "QR code of the shopping list", modifier = Modifier.size(300.dp), filterQuality = FilterQuality.None)
                    Text(
                        "Open the camera on your phone and point it at the code. Tap the text that pops up, then copy it or share it to Notes or Messages.",
                        style = body(15.sp, 700, Color(0xFF5A4A35)),
                    )
                } else {
                    Text("The list is too long for one code. Use Share instead.", style = body(15.sp, 700, Color(0xFF5A4A35)))
                }
            }
        },
    )
}

private fun qrBitmap(text: String): ImageBitmap? = try {
    val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 2, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L)
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 720, 720, hints)
    val px = IntArray(m.width * m.height)
    for (y in 0 until m.height) for (x in 0 until m.width) {
        px[y * m.width + x] = if (m.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    val bmp = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888)
    bmp.setPixels(px, 0, m.width, 0, 0, m.width, m.height)
    bmp.asImageBitmap()
} catch (e: Exception) {
    null
}
