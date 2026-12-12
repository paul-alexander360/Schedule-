package com.alexanderfamily.fridgeboard

import android.content.Context
import android.util.Log
import androidx.compose.runtime.compositionLocalOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

val SLOTS = listOf("breakfast", "lunch", "dinner")
val SLOT_LABEL = mapOf("breakfast" to "Breakfast", "lunch" to "Lunch", "dinner" to "Dinner")

/** Breakfast, lunch and dinner for one day. Empty text = nothing planned. */
data class DayMeals(val breakfast: String = "", val lunch: String = "", val dinner: String = "") {
    fun get(slot: String) = when (slot) {
        "breakfast" -> breakfast
        "lunch" -> lunch
        else -> dinner
    }

    fun with(slot: String, v: String) = when (slot) {
        "breakfast" -> copy(breakfast = v.trim())
        "lunch" -> copy(lunch = v.trim())
        else -> copy(dinner = v.trim())
    }

    fun isEmpty() = breakfast.isBlank() && lunch.isBlank() && dinner.isBlank()
}

data class Recipe(val name: String, val ingredients: String = "", val auto: Boolean = false, val added: Long = 0, val url: String = "")

data class MealData(
    val meals: Map<LocalDate, DayMeals> = emptyMap(),
    val recipes: Map<String, Recipe> = emptyMap(),
    val noAuto: Set<String> = emptySet(), // recipes deleted on purpose: don't save them again
    val shop: Map<LocalDate, ShopWeek> = emptyMap(), // shopping choices, by the week's Monday
) {
    fun day(d: LocalDate) = meals[d] ?: DayMeals()

    fun withDay(d: LocalDate, m: DayMeals) = copy(meals = if (m.isEmpty()) meals - d else meals + (d to m))

    fun recipeBy(name: String): Pair<String, Recipe>? {
        val n = rnorm(name)
        if (n.isEmpty()) return null
        return recipes.entries.firstOrNull { rnorm(it.value.name) == n }?.toPair()
    }

    /** How often each meal was planned, and in which slots. */
    fun counts(): Map<String, MealCount> {
        val c = mutableMapOf<String, MealCount>()
        for (m in meals.values) for (s in SLOTS) {
            val v = m.get(s).trim()
            if (!isRealMeal(v)) continue
            val n = rnorm(v)
            val old = c[n] ?: MealCount(v, 0, emptySet())
            c[n] = old.copy(times = old.times + 1, slots = old.slots + s)
        }
        return c
    }

    /** Saved recipes and planned meals, for suggestions. */
    fun names(): List<String> =
        (recipes.values.map { it.name } + counts().values.map { it.name })
            .filter { it.isNotBlank() }.distinctBy { rnorm(it) }.sortedBy { it.lowercase() }

    /** A meal planned twice is saved as a recipe automatically. */
    fun withAutoRecipes(): MealData {
        var r = recipes
        for ((n, o) in counts()) {
            if (o.times >= 2 && n !in noAuto && r.values.none { rnorm(it.name) == n }) {
                r = r + (rid(o.name) to Recipe(o.name, auto = true, added = System.currentTimeMillis()))
            }
        }
        return if (r === recipes) this else copy(recipes = r)
    }

    companion object {
        private val SKIP = Regex("^(leftovers?|eat(ing)? out|take ?out|out|ffy|fend for yourself|none|skip|-+)$", RegexOption.IGNORE_CASE)
        fun isRealMeal(v: String) = v.isNotBlank() && !SKIP.matches(v.trim()) && !v.trim().endsWith("(leftovers)", ignoreCase = true)
        fun rnorm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "").removeSuffix("s")
        fun rid(name: String) = "r-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(60)
    }
}

/** One extra item typed on the shopping list. */
data class Extra(val id: String, val text: String, val costco: Boolean = false)

/** A week's shopping choices: which items go to Costco, and extra items. */
data class ShopWeek(val costco: Set<String> = emptySet(), val extras: List<Extra> = emptyList(), val removed: Set<String> = emptySet())

data class MealCount(val name: String, val times: Int, val slots: Set<String>)

/** meals.json in the app's private folder: safe writes, a backup copy if the file can't be read. */
class MealStore(context: Context) {
    private val dir = File(context.filesDir, "board").apply { mkdirs() }
    private val file = File(dir, "meals.json")

    fun load(): MealData {
        if (!file.exists()) return MealData()
        return try {
            val o = JSONObject(file.readText())
            val meals = mutableMapOf<LocalDate, DayMeals>()
            o.optJSONObject("meals")?.let { mo ->
                for (k in mo.keys()) {
                    // One bad day never loses the rest.
                    try {
                        val d = LocalDate.parse(k)
                        val m = mo.getJSONObject(k)
                        val dm = DayMeals(m.optString("breakfast"), m.optString("lunch"), m.optString("dinner"))
                        if (!dm.isEmpty()) meals[d] = dm
                    } catch (e: Exception) {
                        Log.w("FridgeBoard", "Skipped a meal day: $k", e)
                    }
                }
            }
            val recipes = mutableMapOf<String, Recipe>()
            o.optJSONObject("recipes")?.let { ro ->
                for (k in ro.keys()) {
                    val r = ro.optJSONObject(k) ?: continue
                    val name = r.optString("name").trim()
                    if (name.isEmpty()) continue
                    recipes[k] = Recipe(name, r.optString("ingredients"), r.optBoolean("auto"), r.optLong("added"), r.optString("url"))
                }
            }
            val na = o.optJSONArray("noAuto")
            val noAuto = if (na == null) emptySet() else (0 until na.length()).map { na.optString(it) }.toSet()
            val shop = mutableMapOf<LocalDate, ShopWeek>()
            o.optJSONObject("shop")?.let { so ->
                for (k in so.keys()) {
                    try {
                        val w = so.getJSONObject(k)
                        val ca = w.optJSONArray("costco")
                        val costco = if (ca == null) emptySet() else (0 until ca.length()).map { ca.optString(it) }.toSet()
                        val ea = w.optJSONArray("extras")
                        val extras = if (ea == null) emptyList() else (0 until ea.length()).mapNotNull { i ->
                            ea.optJSONObject(i)?.let { e -> Extra(e.optString("id"), e.optString("text"), e.optBoolean("costco")) }
                        }.filter { it.text.isNotBlank() }
                        val ra = w.optJSONArray("removed")
                        val removed = if (ra == null) emptySet() else (0 until ra.length()).map { ra.optString(it) }.toSet()
                        shop[LocalDate.parse(k)] = ShopWeek(costco, extras, removed)
                    } catch (e: Exception) {
                        Log.w("FridgeBoard", "Skipped a shopping week: $k", e)
                    }
                }
            }
            MealData(meals, recipes, noAuto, shop)
        } catch (e: Exception) {
            Log.w("FridgeBoard", "meals.json could not be read; keeping a copy and starting fresh", e)
            file.copyTo(File(dir, "meals.bad-${System.currentTimeMillis()}.json"), overwrite = true)
            MealData()
        }
    }

    fun save(d: MealData) {
        try {
            val meals = JSONObject()
            for ((k, m) in d.meals) {
                meals.put(k.toString(), JSONObject().put("breakfast", m.breakfast).put("lunch", m.lunch).put("dinner", m.dinner))
            }
            val recipes = JSONObject()
            for ((k, r) in d.recipes) {
                recipes.put(k, JSONObject().put("name", r.name).put("ingredients", r.ingredients).put("auto", r.auto).put("added", r.added).put("url", r.url))
            }
            val o = JSONObject()
                .put("version", 1)
                .put("meals", meals)
                .put("recipes", recipes)
                .put("noAuto", JSONArray(d.noAuto.toList()))
                .put("shop", JSONObject().also { so ->
                    for ((k, w) in d.shop) {
                        val ea = JSONArray()
                        for (e in w.extras) ea.put(JSONObject().put("id", e.id).put("text", e.text).put("costco", e.costco))
                        so.put(k.toString(), JSONObject().put("costco", JSONArray(w.costco.toList())).put("extras", ea).put("removed", JSONArray(w.removed.toList())))
                    }
                })
            val tmp = File(dir, "meals.json.tmp")
            tmp.writeText(o.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(o.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.w("FridgeBoard", "Could not save meals", e)
        }
    }
}

class MealsState(val data: MealData, val set: (MealData) -> Unit)

val LocalMeals = compositionLocalOf { MealsState(MealData()) {} }
