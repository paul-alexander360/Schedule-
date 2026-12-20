package com.alexanderfamily.fridgeboard

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import kotlin.coroutines.resume

/**
 * Gets a recipe's name and ingredients from its web page.
 *
 * First the page is downloaded directly, which is quick. When a site blocks that, or builds
 * its recipe with scripts after the page loads, the page is opened in a hidden browser
 * (WebView) the way Chrome would show it, and read from there.
 */
object RecipeImport {
    class Problem(msg: String) : Exception(msg)

    /** Adds https:// when the link was typed without it. */
    fun normalize(link: String): String {
        val t = link.trim()
        return if (t.isEmpty() || Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t else "https://$t"
    }

    /** The first web address in shared text, such as "Easy Lasagna https://example.com/lasagna". */
    fun findLink(text: String?): String? =
        text?.let { Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE).find(it)?.value?.trimEnd('.', ',', ')', ']') }

    private const val UA = "Mozilla/5.0 (Linux; Android 14; SM-X200) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    /**
     * Reads the recipe at [link]. [status] is told when the slower browser read starts.
     * Throws [Problem] with a plain message when nothing can be read.
     */
    suspend fun fetch(ctx: Context, link: String, status: (String) -> Unit = {}): WebRecipe {
        val url = normalize(link)
        try {
            URL(url)
        } catch (e: Exception) {
            throw Problem("That link doesn’t look like a web address.")
        }
        // 1. Quick direct download.
        var directProblem: Problem? = null
        try {
            val html = withContext(Dispatchers.IO) { download(url) }
            withContext(Dispatchers.Default) { RecipeParse.parse(html, url) }
                ?.let { if (it.ingredients.isNotEmpty()) return it }
        } catch (e: Problem) {
            directProblem = e
        }
        // 2. Open it in a hidden browser.
        status("Opening the page in a browser…")
        val html = withContext(Dispatchers.Main) { BrowserRead.html(ctx.applicationContext, url) }
        if (html != null) {
            withContext(Dispatchers.Default) { RecipeParse.parse(html, url) }
                ?.let { if (it.ingredients.isNotEmpty()) return it }
            throw Problem("Couldn’t find a list of ingredients on that page. Tap Open page and copy them in.")
        }
        throw directProblem ?: Problem("Couldn’t read that page. Tap Open page and copy the ingredients in.")
    }

    private fun download(link: String): String {
        var url = URL(link)
        // Follow redirects ourselves so http → https hops work too.
        repeat(6) {
            val c = url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.instanceFollowRedirects = false
                // Some sites refuse requests that don't look like a browser.
                c.setRequestProperty("User-Agent", UA)
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw Problem("That page sent us somewhere without an address.")
                    url = URL(url, loc)
                    return@repeat
                }
                if (code !in 200..299) throw Problem("That site answered with error $code.")
                val bytes = c.inputStream.use { it.readBytes() }
                return String(bytes, charsetOf(c.contentType, bytes))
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

    /** The page's text encoding, from the server's answer or the page's own <meta charset>. */
    private fun charsetOf(contentType: String?, bytes: ByteArray): Charset {
        val fromHeader = contentType?.let { Regex("charset=\"?([\\w-]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
        val fromMeta = fromHeader ?: Regex("<meta[^>]+charset=[\"']?([\\w-]+)", RegexOption.IGNORE_CASE)
            .find(String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1))?.groupValues?.get(1)
        return try {
            fromMeta?.let { Charset.forName(it) } ?: Charsets.UTF_8
        } catch (e: Exception) {
            Charsets.UTF_8
        }
    }
}

/**
 * Loads a page in a hidden WebView and hands back its HTML after scripts have run.
 * Waits for the recipe to appear (a Recipe summary or an ingredient list), up to about 20 seconds.
 * Must be called on the main thread. Returns null when the page won't load.
 */
private object BrowserRead {
    private const val CHECK = """(function(){
        var d=document;
        var ready = d.querySelector('script[type="application/ld+json"]') && /Recipe/i.test(Array.prototype.map.call(d.querySelectorAll('script[type="application/ld+json"]'),function(s){return s.textContent}).join(' '));
        ready = ready || d.querySelector('[itemprop=recipeIngredient],li.wprm-recipe-ingredient,.tasty-recipes-ingredients li,.mv-create-ingredients li,.mntl-structured-ingredients__list-item');
        return (ready?'1':'0') + d.documentElement.outerHTML;
    })()"""

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun html(ctx: Context, url: String): String? {
        val web = WebView(ctx)
        try {
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = true
            web.settings.loadsImagesAutomatically = false
            web.settings.blockNetworkImage = true
            // Look like regular Chrome: some sites turn away in-app browsers marked "wv".
            web.settings.userAgentString = android.webkit.WebSettings.getDefaultUserAgent(ctx).replace("; wv", "")
            // Lay it out like a tablet screen so pages render their normal layout.
            web.measure(View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
            web.layout(0, 0, 1200, 2000)
            var loaded = false
            var failed = false
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, u: String?) {
                    loaded = true
                }

                override fun onReceivedError(view: WebView?, req: android.webkit.WebResourceRequest?, err: android.webkit.WebResourceError?) {
                    if (req?.isForMainFrame == true) failed = true
                }
            }
            web.loadUrl(url)
            var last: String? = null
            withTimeoutOrNull(20_000) {
                // Check every second; once the page has finished loading, give up 6 seconds later.
                var sinceLoad = 0
                while (!failed) {
                    kotlinx.coroutines.delay(1_000)
                    val got = eval(web, CHECK) ?: continue
                    if (got.length > 1) last = got.substring(1)
                    if (got.startsWith("1")) break
                    if (loaded && ++sinceLoad >= 6) break
                }
            }
            return if (failed && last == null) null else last
        } catch (e: Exception) {
            Log.w("FridgeBoard", "Browser read failed", e)
            return null
        } finally {
            Handler(Looper.getMainLooper()).post { web.stopLoading(); web.destroy() }
        }
    }

    /** Runs JavaScript and returns its string result. */
    private suspend fun eval(web: WebView, js: String): String? = suspendCancellableCoroutine { k ->
        web.evaluateJavascript(js) { raw ->
            val s = try {
                if (raw == null || raw == "null") null else JSONTokener(raw).nextValue() as? String
            } catch (e: Exception) {
                null
            }
            if (k.isActive) k.resume(s)
        }
    }
}
