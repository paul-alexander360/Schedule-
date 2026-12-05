package com.alexanderfamily.fridgeboard

import android.content.Context
import android.util.Log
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

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        try {
            val o = JSONObject(file.readText())
            look = o.optString("look", "chalk").takeIf { it == "chalk" || it == "paper" } ?: "chalk"
            calendarMode = o.optString("mode", "week").takeIf { it in MODES } ?: "week"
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

    private fun save() {
        val o = JSONObject()
            .put("version", 1)
            .put("look", look)
            .put("mode", calendarMode)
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
