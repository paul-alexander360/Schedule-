package com.alexanderfamily.fridgeboard

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** What a recipe web page says: its name and ingredient lines. */
data class WebRecipe(val name: String, val ingredients: List<String>)

/**
 * Finds the recipe name and ingredient lines in a recipe page's HTML. Tries, in order:
 *  1. the hidden schema.org "Recipe" summary most sites include for Google (JSON-LD),
 *  2. ingredient markup (itemprop="recipeIngredient"),
 *  3. the ingredient lists of common recipe plugins (WP Recipe Maker, Tasty, Mediavine…),
 *  4. the first list under a heading that says "Ingredients".
 * Returns null when none of these find any ingredients.
 */
object RecipeParse {

    fun parse(html: String, pageUrl: String = ""): WebRecipe? {
        val doc = Jsoup.parse(html, pageUrl)
        val fallbackName = pageName(doc)
        fromJsonLd(doc)?.let { return it.copy(name = it.name.ifBlank { fallbackName }) }
        val lines = fromMicrodata(doc) ?: fromPlugins(doc) ?: fromHeading(doc) ?: return null
        return WebRecipe(fallbackName, lines)
    }

    // ---- 1. schema.org JSON-LD ----

    private fun fromJsonLd(doc: Document): WebRecipe? {
        for (s in doc.select("script[type~=(?i)application/ld\\+json]")) {
            val raw = s.data().trim()
                .removePrefix("<!--").removeSuffix("-->")
                .removePrefix("//<![CDATA[").removeSuffix("//]]>").trim()
            val root: Any = try {
                if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw)
            } catch (e: Exception) {
                continue
            }
            val r = findRecipe(root, 0) ?: continue
            val lines = clean(flatten(r.opt("recipeIngredient") ?: r.opt("ingredients")))
            if (lines.isNotEmpty()) return WebRecipe(tidy(r.optString("name")), lines)
        }
        return null
    }

    /** Ingredient lists come as an array of strings, a single string, or now and then nested arrays/objects. */
    private fun flatten(x: Any?): List<String> = when (x) {
        null, JSONObject.NULL -> emptyList()
        is JSONArray -> (0 until x.length()).flatMap { flatten(x.opt(it)) }
        is JSONObject -> listOf(x.optString("text").ifBlank { x.optString("name") })
        else -> x.toString().split('\n')
    }

    private fun isRecipe(o: JSONObject): Boolean = when (val t = o.opt("@type")) {
        is String -> t.equals("Recipe", true) || t.endsWith("/Recipe", true)
        is JSONArray -> (0 until t.length()).any { t.optString(it).let { s -> s.equals("Recipe", true) || s.endsWith("/Recipe", true) } }
        else -> false
    }

    private fun findRecipe(x: Any?, depth: Int): JSONObject? {
        if (depth > 8) return null
        return when (x) {
            is JSONObject -> {
                if (isRecipe(x)) return x
                for (k in x.keys()) findRecipe(x.opt(k), depth + 1)?.let { return it }
                null
            }
            is JSONArray -> {
                for (i in 0 until x.length()) findRecipe(x.opt(i), depth + 1)?.let { return it }
                null
            }
            else -> null
        }
    }

    // ---- 2. microdata ----

    private fun fromMicrodata(doc: Document): List<String>? =
        clean(doc.select("[itemprop=recipeIngredient], [itemprop=ingredients]").map { it.text() }).ifEmpty { null }

    // ---- 3. common recipe plugins and site layouts ----

    private val PLUGINS = listOf(
        "li.wprm-recipe-ingredient",                // WP Recipe Maker (most food blogs)
        ".tasty-recipes-ingredients li",            // Tasty Recipes
        ".tasty-recipe-ingredients li",
        ".mv-create-ingredients li",                // Mediavine Create
        ".wpzoom-recipe-card .ingredients-list li", // Recipe Card Blocks
        ".ingredients-list li.ingredient",
        ".mntl-structured-ingredients__list-item",  // Allrecipes, Serious Eats, Simply Recipes
        "[data-testid=IngredientList] li",          // NYT Cooking, Bon Appétit
        "[class*=IngredientList] li",
        ".recipe-ingredients li",
        ".ingredients li",
        ".ingredient-list li",
        "li.ingredient",
    )

    private fun fromPlugins(doc: Document): List<String>? {
        for (sel in PLUGINS) {
            val lines = clean(doc.select(sel).map { it.text() })
            if (lines.size >= 2) return lines
        }
        return null
    }

    // ---- 4. a list under an "Ingredients" heading ----

    private val HEADING = Regex("^\\s*(the\\s+)?ingredients\\s*:?\\s*$", RegexOption.IGNORE_CASE)

    private fun fromHeading(doc: Document): List<String>? {
        val heads = doc.select("h1, h2, h3, h4, h5, h6, strong, b, p, span, div").filter {
            it.ownText().isNotBlank() && HEADING.matches(it.text()) && it.text().length < 30
        }
        for (h in heads) {
            val list = nextList(h) ?: continue
            val lines = clean(list.select("li").map { it.text() })
            if (lines.size >= 2) return lines
        }
        return null
    }

    /** The first <ul> or <ol> that comes after this element in the page, within a short distance. */
    private fun nextList(h: Element): Element? {
        var e: Element? = h
        var steps = 0
        while (e != null && steps < 6) {
            var sib = e.nextElementSibling()
            var hops = 0
            while (sib != null && hops < 8) {
                if (sib.tagName() == "ul" || sib.tagName() == "ol") return sib
                sib.selectFirst("ul, ol")?.let { return it }
                sib = sib.nextElementSibling()
                hops++
            }
            e = e.parent()
            steps++
        }
        return null
    }

    // ---- helpers ----

    private fun pageName(doc: Document): String {
        val og = doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
        val h1 = doc.selectFirst("h1")?.text().orEmpty()
        val t = tidy(og.ifBlank { h1 }.ifBlank { doc.title() })
        // "Easy Lasagna Recipe | Some Blog" → "Easy Lasagna Recipe"
        return t.split(" | ", " – ", " - ").first().trim()
    }

    /** Leading checkbox / bullet characters some sites put in front of each line. */
    private val BULLET = Regex("^[\\s▢☐□■●•◦·*\\-–—]+")

    private fun clean(lines: List<String>): List<String> =
        lines.map { tidy(it).replace(BULLET, "").trim() }
            .filter { it.isNotBlank() && it.length <= 250 }
            .distinct()
            .take(80)

    /** Strips tags and HTML codes (&amp;, &#189;) and extra spaces. */
    fun tidy(s: String): String {
        if (s.isBlank()) return ""
        var t = s
        if (t.contains('<')) t = Jsoup.parse(t).text()
        // Some sites encode twice ("&amp;amp;"), so decode up to twice.
        repeat(2) { if (t.contains('&')) t = Parser.unescapeEntities(t, false) }
        return t.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    }
}
