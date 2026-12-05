package com.alexanderfamily.fridgeboard

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Board settings, kept as a JSON file in the app's private folder.
 * Writes go to a temp file first and are then renamed, so a crash
 * never leaves a half-written file. A bad file is backed up and reset
 * instead of crashing the app.
 */
class Store(context: Context) {
    private val dir = File(context.filesDir, "board").apply { mkdirs() }
    private val file = File(dir, "settings.json")

    var look: String = "chalk"
        private set
    var calendarMode: String = "week"
        private set
    var calPrefs: CalPrefs = CalPrefs()
        private set
    var drivePrefs: DrivePrefs = DrivePrefs()
        private set
    var showPrefs: ShowPrefs = ShowPrefs()
        private set

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        try {
            val o = JSONObject(file.readText())
            look = o.optString("look", "chalk").takeIf { it == "chalk" || it == "paper" } ?: "chalk"
            calendarMode = o.optString("mode", "week").takeIf { it in MODES } ?: "week"
            o.optJSONObject("drive")?.let { d ->
                drivePrefs = DrivePrefs(
                    home = d.optString("home", ""),
                    key = d.optString("key", ""),
                    buffer = d.optInt("buffer", 5).coerceIn(0, 60),
                    testDay = d.optString("testDay", ""),
                )
            }
            o.optJSONObject("show")?.let { d ->
                showPrefs = ShowPrefs(
                    idle = d.optInt("idle", 10).coerceIn(0, 120),
                    secs = d.optInt("secs", 12).coerceIn(3, 300),
                )
            }
            val c = o.optJSONObject("cal")
            fun longs(a: JSONArray?) = if (a == null) emptySet() else (0 until a.length()).map { a.optLong(it) }.toSet()
            fun strs(a: JSONArray?) = if (a == null) emptySet() else (0 until a.length()).map { a.optString(it) }.toSet()
            calPrefs = if (c == null) {
                // Older settings only had hidden calendars.
                CalPrefs(hidden = longs(o.optJSONArray("hiddenCals")))
            } else {
                val n = c.optJSONObject("names")
                val names = mutableMapOf<Long, String>()
                if (n != null) for (k in n.keys()) k.toLongOrNull()?.let { names[it] = n.optString(k) }
                CalPrefs(
                    chosen = c.optBoolean("chosen", false),
                    accounts = strs(c.optJSONArray("accounts")),
                    removed = longs(c.optJSONArray("removed")),
                    hidden = longs(c.optJSONArray("hidden")),
                    names = names,
                )
            }
        } catch (e: Exception) {
            Log.w("FridgeBoard", "settings.json could not be read; keeping a copy and starting fresh", e)
            file.copyTo(File(dir, "settings.bad-${System.currentTimeMillis()}.json"), overwrite = true)
        }
    }

    fun setLook(v: String) {
        look = v
        save()
    }

    fun setCalendarMode(v: String) {
        calendarMode = v
        save()
    }

    fun setDrivePrefs(v: DrivePrefs) {
        drivePrefs = v
        save()
    }

    fun setShowPrefs(v: ShowPrefs) {
        showPrefs = v
        save()
    }

    fun setCalPrefs(v: CalPrefs) {
        calPrefs = v
        save()
    }

    private fun save() {
        val o = JSONObject()
            .put("version", 2)
            .put("look", look)
            .put("mode", calendarMode)
            .put(
                "drive",
                JSONObject()
                    .put("home", drivePrefs.home)
                    .put("key", drivePrefs.key)
                    .put("buffer", drivePrefs.buffer)
                    .put("testDay", drivePrefs.testDay),
            )
            .put("show", JSONObject().put("idle", showPrefs.idle).put("secs", showPrefs.secs))
            .put(
                "cal",
                JSONObject()
                    .put("chosen", calPrefs.chosen)
                    .put("accounts", JSONArray(calPrefs.accounts.toList()))
                    .put("removed", JSONArray(calPrefs.removed.toList()))
                    .put("hidden", JSONArray(calPrefs.hidden.toList()))
                    .put("names", JSONObject().also { n -> calPrefs.names.forEach { (k, v) -> n.put(k.toString(), v) } }),
            )
        val tmp = File(dir, "settings.json.tmp")
        tmp.writeText(o.toString(2))
        if (!tmp.renameTo(file)) {
            file.writeText(o.toString(2))
            tmp.delete()
        }
    }

    companion object {
        val MODES = listOf("week", "next7", "2wk", "month")
    }
}
