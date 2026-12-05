package com.alexanderfamily.fridgeboard

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.hypot

/** Home address, TomTom key, leave-by cushion and the alert test day. */
data class DrivePrefs(
    val home: String = "",
    val key: String = "",
    val buffer: Int = 5,
    val testDay: String = "",
)

data class LatLon(val lat: Double, val lon: Double)

/** One drive-time answer from TomTom. */
data class Drive(
    val secs: Int,         // travel time with traffic
    val delay: Int,        // extra time caused by traffic right now
    val at: Long,          // when TomTom was asked (ms)
    val place: String,     // what TomTom found for the event's location
)

/** Calls to TomTom's Search and Routing services. */
object TomTom {
    private fun get(url: String): JSONObject? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            val code = c.responseCode
            if (code == 403 || code == 401) throw KeyProblem()
            if (code !in 200..299) {
                Log.w("FridgeBoard", "TomTom answered $code")
                null
            } else {
                JSONObject(c.inputStream.bufferedReader().readText())
            }
        } finally {
            c.disconnect()
        }
    }

    class KeyProblem : Exception("TomTom key refused")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun dist(a: LatLon, b: LatLon) = hypot(a.lat - b.lat, (a.lon - b.lon) * cos(Math.toRadians(a.lat)))

    /** Finds a place; when [near] is given, the closest match wins. */
    fun find(key: String, query: String, near: LatLon?): Pair<LatLon, String>? {
        val q = enc(query.trim())
        val bias = if (near != null) "&lat=${near.lat}&lon=${near.lon}" else ""
        for (base in listOf("search/2/geocode/$q.json?limit=5", "search/2/search/$q.json?limit=5&typeahead=false")) {
            val o = get("https://api.tomtom.com/$base$bias&key=${enc(key)}") ?: continue
            val rs = o.optJSONArray("results") ?: continue
            val found = (0 until rs.length()).mapNotNull { i ->
                val r = rs.optJSONObject(i) ?: return@mapNotNull null
                val p = r.optJSONObject("position") ?: return@mapNotNull null
                val ll = LatLon(p.optDouble("lat"), p.optDouble("lon"))
                if (ll.lat.isNaN() || ll.lon.isNaN()) return@mapNotNull null
                val name = r.optJSONObject("poi")?.optString("name").orEmpty()
                val addr = r.optJSONObject("address")?.optString("freeformAddress").orEmpty()
                ll to listOf(name, addr).filter { it.isNotBlank() }.joinToString(", ")
            }
            if (found.isEmpty()) continue
            return if (near != null) found.minByOrNull { dist(it.first, near) } else found.first()
        }
        return null
    }

    /** Drive time with traffic, arriving at [arrive]. */
    fun route(key: String, from: LatLon, to: LatLon, arrive: LocalDateTime): Pair<Int, Int>? {
        val zone = ZoneId.systemDefault()
        val soon = Duration.between(LocalDateTime.now(), arrive).toMinutes() < 180
        // Within 3 hours: leave now with live traffic. Later: TomTom's expected traffic for that time.
        val time = if (soon) "" else "&arriveAt=" + enc(arrive.atZone(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
        val url = "https://api.tomtom.com/routing/1/calculateRoute/" +
            "${from.lat},${from.lon}:${to.lat},${to.lon}/json?traffic=true&travelMode=car$time&key=${enc(key)}"
        val o = get(url) ?: return null
        val s = o.optJSONArray("routes")?.optJSONObject(0)?.optJSONObject("summary") ?: return null
        if (!s.has("travelTimeInSeconds")) return null
        return s.optInt("travelTimeInSeconds") to s.optInt("trafficDelayInSeconds", 0)
    }
}

/**
 * Keeps drive times for today's and tomorrow's appointments that have a place,
 * and checks traffic again 2 h, 1.5 h, 1 h, 45, 30 and 15 minutes before each one.
 */
class TrafficEngine(private val ctx: Context) {
    val drives = mutableStateMapOf<String, Drive>()
    val status = mutableStateOf("")
    private val geo = mutableMapOf<String, Pair<LatLon, String>?>()
    private var homeFor = ""
    private var home: LatLon? = null

    fun driveFor(e: Ev): Drive? = drives[keyOf(e)]

    fun keyOf(e: Ev) = e.key + "|" + e.location.trim().lowercase()

    fun arrival(e: Ev): LocalDateTime? = e.start?.let { e.date.atTime(it) }

    fun leaveBy(e: Ev, d: Drive, buffer: Int): LocalDateTime? =
        arrival(e)?.minusSeconds(d.secs.toLong())?.minusMinutes(buffer.toLong())

    fun testing(p: DrivePrefs, e: Ev? = null) =
        p.testDay == LocalDate.now().toString() && (e == null || e.date == LocalDate.now())

    /** True when traffic adds 15 minutes or more to a drive that is still ahead. */
    fun alert(e: Ev, p: DrivePrefs): Boolean {
        if (e.location.isBlank() || e.start == null) return false
        if (testing(p, e)) return true
        val d = driveFor(e) ?: return false
        val a = arrival(e) ?: return false
        return a.isAfter(LocalDateTime.now()) && d.delay >= 900
    }

    fun forget() {
        drives.clear()
        geo.clear()
        home = null
        homeFor = ""
    }

    private val checkpoints = listOf(120L, 90L, 60L, 45L, 30L, 15L)

    private fun needs(e: Ev, now: LocalDateTime): Boolean {
        val a = arrival(e) ?: return false
        if (!a.isAfter(now)) return false
        val d = driveFor(e) ?: return true
        val atTime = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(d.at), ZoneId.systemDefault())
        val mins = Duration.between(now, a).toMinutes()
        val maxAge = if (mins < 24 * 60) Duration.ofMinutes(30) else Duration.ofHours(6)
        if (Duration.between(atTime, now) > maxAge) return true
        val passed = checkpoints.map { a.minusMinutes(it) }.filter { !it.isAfter(now) }.maxOrNull() ?: return false
        return atTime.isBefore(passed)
    }

    /** One pass: called once a minute. */
    suspend fun refresh(p: DrivePrefs, prefs: CalPrefs, force: Ev? = null) = withContext(Dispatchers.IO) {
        if (p.key.isBlank()) { status.value = "Add your TomTom key to see drive times."; return@withContext }
        if (p.home.isBlank()) { status.value = "Add your home address to see drive times."; return@withContext }
        try {
            if (home == null || homeFor != p.home) {
                val h = TomTom.find(p.key, p.home, null)
                if (h == null) { status.value = "TomTom couldn’t find your home address. Check it below."; return@withContext }
                home = h.first
                homeFor = p.home
            }
            val h = home ?: return@withContext
            val now = LocalDateTime.now()
            val list = if (force != null) listOf(force) else {
                val cals = CalendarRepo.calendars(ctx)
                val shown = cals.filter { prefs.shows(it) }.map { it.id }.toSet()
                val today = LocalDate.now()
                CalendarRepo.events(ctx, today, today.plusDays(1), shown).values.flatten()
                    .filter { it.location.isNotBlank() && it.start != null }
            }
            for (e in list.filter { force != null || needs(it, now) }.take(10)) {
                val a = arrival(e) ?: continue
                if (!a.isAfter(now)) continue
                val gk = e.location.trim().lowercase()
                val place = if (geo.containsKey(gk)) geo[gk] else TomTom.find(p.key, e.location, h).also { geo[gk] = it }
                if (place == null) continue
                val r = TomTom.route(p.key, h, place.first, a) ?: continue
                drives[keyOf(e)] = Drive(r.first, r.second, System.currentTimeMillis(), place.second)
            }
            status.value = "Using TomTom. Appointments with a place show the drive with traffic and when to leave."
        } catch (e: TomTom.KeyProblem) {
            status.value = "TomTom didn’t accept the key. Check it below."
        } catch (e: Exception) {
            Log.w("FridgeBoard", "Traffic check failed", e)
            status.value = "TomTom didn’t answer just now. It will try again."
        }
    }
}

/** Minutes as "42 min" or "1 hr 5 min". */
fun mins(secs: Int): String {
    val m = (secs + 30) / 60
    return if (m < 60) "$m min" else "${m / 60} hr" + if (m % 60 != 0) " ${m % 60} min" else ""
}

class TrafficState(
    val engine: TrafficEngine,
    val prefs: DrivePrefs,
    val setPrefs: (DrivePrefs) -> Unit,
)

val LocalTraffic = compositionLocalOf<TrafficState?> { null }

/** Flips every 0.6 s so traffic alerts blink red and white. */
val LocalBlink = compositionLocalOf { false }
