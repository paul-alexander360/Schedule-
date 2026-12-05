package com.alexanderfamily.fridgeboard

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** One Google calendar that is synced to this device. */
data class CalInfo(val id: Long, val name: String, val account: String, val color: Int)

/** Which accounts and calendars the family chose for the board. */
data class CalPrefs(
    val chosen: Boolean = false,            // false: every account on the device is on the board
    val accounts: Set<String> = emptySet(), // added accounts, lower case
    val removed: Set<Long> = emptySet(),    // calendars taken off the app completely
    val hidden: Set<Long> = emptySet(),     // calendars unticked for now
    val names: Map<Long, String> = emptyMap(), // names chosen for the board
) {
    fun accountOn(a: String) = !chosen || a.lowercase() in accounts
    fun onBoard(c: CalInfo) = accountOn(c.account) && c.id !in removed
    fun shows(c: CalInfo) = onBoard(c) && c.id !in hidden
    fun nameOf(c: CalInfo) = names[c.id]?.takeIf { it.isNotBlank() } ?: c.name
}

/** One appointment on one day. */
data class Ev(
    val key: String,
    val calId: Long,
    val title: String,
    val date: LocalDate,
    val start: LocalTime?, // null = all day
    val end: LocalTime?,
    val location: String,
    val notes: String,
    val color: Int,
)

/**
 * Reads Google Calendar through the calendars synced to this device
 * (the Google accounts in the phone's Settings → Accounts). No separate
 * sign-in is needed: Android keeps them in sync.
 */
object CalendarRepo {
    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(ctx: Context): List<CalInfo> {
        if (!hasPermission(ctx)) return emptyList()
        val out = mutableListOf<CalInfo>()
        try {
            ctx.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.CALENDAR_COLOR,
                ),
                null, null,
                CalendarContract.Calendars.ACCOUNT_NAME + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    out += CalInfo(
                        id = c.getLong(0),
                        name = c.getString(1) ?: "Calendar",
                        account = c.getString(2) ?: "",
                        color = if (c.isNull(3)) 0xFF2F6FDE.toInt() else c.getInt(3),
                    )
                }
            }
        } catch (e: Exception) {
            Log.w("FridgeBoard", "Could not read calendars", e)
        }
        // Some devices sync the same Google calendar twice: keep one of each.
        return out.distinctBy { it.account.lowercase() + "|" + it.name.lowercase() }
    }

    /** Distinct account names, in order. */
    fun accounts(cals: List<CalInfo>): List<String> =
        cals.map { it.account }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }

    /** Appointments from [from] up to and including [to], grouped by day. */
    fun events(ctx: Context, from: LocalDate, to: LocalDate, shown: Set<Long>): Map<LocalDate, List<Ev>> {
        if (!hasPermission(ctx)) return emptyMap()
        val zone = ZoneId.systemDefault()
        // Widen by a day each side so all-day events (stored in UTC) are never missed.
        val begin = from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = to.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, begin)
            ContentUris.appendId(it, end)
        }.build()
        val out = mutableMapOf<LocalDate, MutableList<Ev>>()
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.EVENT_LOCATION,
                    CalendarContract.Instances.DESCRIPTION,
                    CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.CALENDAR_ID,
                    CalendarContract.Instances.DISPLAY_COLOR,
                    CalendarContract.Instances.STATUS,
                ),
                null, null,
                CalendarContract.Instances.BEGIN + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val calId = c.getLong(7)
                    if (calId !in shown) continue
                    if (!c.isNull(9) && c.getInt(9) == CalendarContract.Events.STATUS_CANCELED) continue
                    val id = c.getLong(0)
                    val b = c.getLong(1)
                    val e = c.getLong(2)
                    val allDay = c.getInt(6) == 1
                    val base = Ev(
                        key = "",
                        calId = calId,
                        title = c.getString(3)?.takeIf { it.isNotBlank() } ?: "Busy",
                        date = LocalDate.MIN,
                        start = null,
                        end = null,
                        location = c.getString(4) ?: "",
                        notes = c.getString(5) ?: "",
                        color = if (c.isNull(8)) 0xFF2F6FDE.toInt() else c.getInt(8),
                    )
                    if (allDay) {
                        // All-day events are stored as UTC midnights; the end day is not included.
                        val d0 = Instant.ofEpochMilli(b).atZone(ZoneOffset.UTC).toLocalDate()
                        val d1 = Instant.ofEpochMilli(e).atZone(ZoneOffset.UTC).toLocalDate()
                        var d = d0
                        var n = 0
                        while ((d.isBefore(d1) || d == d0) && n < 31) {
                            if (!d.isBefore(from) && !d.isAfter(to)) {
                                out.getOrPut(d) { mutableListOf() } += base.copy(key = "$id|$b|$d", date = d)
                            }
                            d = d.plusDays(1)
                            n++
                        }
                    } else {
                        val s = LocalDateTime.ofInstant(Instant.ofEpochMilli(b), zone)
                        val f = LocalDateTime.ofInstant(Instant.ofEpochMilli(e), zone)
                        val d = s.toLocalDate()
                        if (d.isBefore(from) || d.isAfter(to)) continue
                        out.getOrPut(d) { mutableListOf() } += base.copy(
                            key = "$id|$b",
                            date = d,
                            start = s.toLocalTime(),
                            end = if (f.toLocalDate() == d) f.toLocalTime() else null,
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("FridgeBoard", "Could not read events", e)
        }
        // All-day first, then by start time.
        return out.mapValues { (_, l) -> l.sortedWith(compareBy({ it.start != null }, { it.start })) }
    }
}
