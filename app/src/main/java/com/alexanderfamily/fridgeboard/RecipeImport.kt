package com.alexanderfamily.fridgeboard

import android.text.Html
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** What a recipe web page says: its name and ingredient lines. */
data class WebRecipe(val name: String, val ingredients: List<String>)

/**
 * Reads ingredients from a recipe web page. Most recipe sites describe the recipe in a
 * hidden schema.org "Recipe" block for search engines; that is read first. Pages without
 * one fall back to ingredient markup (itemprop="recipeIngredient").
 * Call off the main thread. Throws with a plain message when nothing can be read.
 */
object RecipeImport {
    class Problem(msg: String) : Exception(msg)

    /** Adds https:// when the link was typed without it. */
    fun normalize(link: String): String {
        val t = link.trim()
        return if (t.isEmpty() || Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t else "https://$t"
    }

    fun fetch(link: String): WebRecipe {
        val html = download(normalize(link))
        val r = fromJsonLd(html) ?: fromMicrodata(html)
        if (r == null || r.ingredients.isEmpty()) throw Problem("Couldn’t find a list of ingredients on that page.")
        return r
    }

    private fun download(link: String): String {
        var url = try { URL(link) } catch (e: Exception) { throw Problem("That link doesn’t look like a web address.") }
        // Follow redirects ourselves so http → https hops work too.
        repeat(6) {
            val c = url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.instanceFollowRedirects = false
                // Some sites refuse requests that don't look like a browser.
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml")
                c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw Problem("That page sent us somewhere without an address.")
                    url = URL(url, loc)
                    return@repeat
                }
                if (code !in 200..299) throw Problem("That site answered with error $code.")
                return c.inputStream.bufferedReader().use { it.readText() }
            } catch (e: Problem) {
                throw e
            } catch (e: Exception) {
                Log.w("FridgeBoard", "Recipe page download failed", e)
                throw Problem("Couldn’t reach that page. Check the link and the Wi-Fi.")
            } finally {
                c.disconnect()
            }
        }
        throw Problem("That page redirected too many times.")
    }

    // ---- schema.org JSON-LD ----

    private val LD = Regex(
        "<script[^>]*type\\s*=\\s*[\"']?application/ld\\+json[\"']?[^>]*>(.*?)</script>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private fun fromJsonLd(html: String): WebRecipe? {
        for (m in LD.findAll(html)) {
            val raw = m.groupValues[1].trim().removePrefix("<!--").removeSuffix("-->").trim()
            val root: Any = try {
                if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw)
            } catch (e: Exception) {
                continue
            }
            val r = findRecipe(root, 0) ?: continue
            val ing = r.optJSONArray("recipeIngredient") ?: r.optJSONArray("ingredients")
            val lines = if (ing != null) (0 until ing.length()).map { ing.optString(it) }
            else (r.optString("recipeIngredient").ifBlank { r.optString("ingredients") }).split('\n')
            val clean = lines.map { tidy(it) }.filter { it.isNotBlank() }
            if (clean.isNotEmpty()) return WebRecipe(tidy(r.optString("name")), clean)
        }
        return null
    }

    private fun isRecipe(o: JSONObject): Boolean {
        val t = o.opt("@type")
        return when (t) {
            is String -> t.equals("Recipe", true) || t.endsWith("/Recipe", true)
            is JSONArray -> (0 until t.length()).any { t.optString(it).equals("Recipe", true) }
            else -> false
        }
    }

    private fun findRecipe(x: Any?, depth: Int): JSONObject? {
        if (depth > 6) return null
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

    // ---- microdata fallback ----

    private val ITEM = Regex(
        "<(\\w+)[^>]*itemprop\\s*=\\s*[\"'](?:recipeIngredient|ingredients)[\"'][^>]*>(.*?)</\\1>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val TITLE = Regex("<h1[^>]*>(.*?)</h1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private fun fromMicrodata(html: String): WebRecipe? {
        val lines = ITEM.findAll(html).map { tidy(it.groupValues[2]) }.filter { it.isNotBlank() }.distinct().toList()
        if (lines.isEmpty()) return null
        return WebRecipe(TITLE.find(html)?.let { tidy(it.groupValues[1]) } ?: "", lines)
    }

    /** Strips tags and HTML codes (&amp;, &#189;) and extra spaces. */
    private fun tidy(s: String): String {
        if (s.isBlank()) return ""
        var t = s.replace(Regex("<[^>]+>"), " ")
        // Some sites encode twice ("&amp;amp;"), so decode up to twice.
        repeat(2) { if (t.contains('&')) t = Html.fromHtml(t, Html.FROM_HTML_MODE_LEGACY).toString() }
        return t.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    }
}
