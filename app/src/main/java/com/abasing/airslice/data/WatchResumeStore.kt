package com.abasing.airslice.data

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where one watched stream stopped, persisted so the guest browser can paint
 * the 2px resume hairlines and the host hub can show the synced
 * "Continue • title (17:33)" chip from the 2026 redesign prototype.
 *
 * Keys are "host|path" so the same file on a different host never inherits a
 * foreign position. The most recent entry drives the Continue chip.
 */
@Singleton
class WatchResumeStore @Inject constructor(
    @ApplicationContext context: Context
) {

    data class Entry(
        val host: String,
        val path: String,
        val name: String,
        val positionMillis: Long,
        val durationMillis: Long,
        val updatedAtMillis: Long
    ) {
        val percent: Int
            get() = if (durationMillis > 0) {
                ((positionMillis * 100) / durationMillis).toInt().coerceIn(0, 100)
            } else 0
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences("airslice_watch_resume", Context.MODE_PRIVATE)

    private val _entries = MutableStateFlow(loadEntries())
    val entries: StateFlow<Map<String, Entry>> = _entries.asStateFlow()

    fun key(host: String, path: String): String = "$host|$path"

    /** Live map of every remembered position, newest writes included. */
    fun positionFor(host: String, path: String): Entry? = _entries.value[key(host, path)]

    /** The entry to surface in the Home "Continue" chip, if any. */
    fun lastWatched(): Entry? = _entries.value.values.maxByOrNull { it.updatedAtMillis }

    fun savePosition(host: String, path: String, name: String, positionMillis: Long, durationMillis: Long) {
        if (name.isBlank()) return
        val key = key(host, path)
        val entry = Entry(
            host = host,
            path = path,
            name = name,
            positionMillis = positionMillis.coerceAtLeast(0L),
            durationMillis = durationMillis.coerceAtLeast(0L),
            updatedAtMillis = System.currentTimeMillis()
        )
        prefs.edit().putString(key, encode(entry)).apply()
        _entries.value = _entries.value + (key to entry)
    }

    /** Watched to the end (or user reset): drop the hairline and chip entry. */
    fun clearPosition(host: String, path: String) {
        val key = key(host, path)
        prefs.edit().remove(key).apply()
        _entries.value = _entries.value - key
    }

    private fun loadEntries(): Map<String, Entry> {
        val result = mutableMapOf<String, Entry>()
        for ((key, raw) in prefs.all) {
            val entry = (raw as? String)?.let { decode(it) } ?: continue
            result[key] = entry
        }
        return result
    }

    private fun encode(entry: Entry): String {
        return JSONObject().apply {
            put("host", entry.host)
            put("path", entry.path)
            put("name", entry.name)
            put("position", entry.positionMillis)
            put("duration", entry.durationMillis)
            put("updatedAt", entry.updatedAtMillis)
        }.toString()
    }

    private fun decode(raw: String): Entry? {
        return try {
            val json = JSONObject(raw)
            Entry(
                host = json.optString("host"),
                path = json.optString("path"),
                name = json.optString("name"),
                positionMillis = json.optLong("position"),
                durationMillis = json.optLong("duration"),
                updatedAtMillis = json.optLong("updatedAt")
            )
        } catch (_: Exception) {
            null
        }
    }
}
