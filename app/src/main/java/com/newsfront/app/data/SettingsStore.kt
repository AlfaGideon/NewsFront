package com.newsfront.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Настройки приложения: источники, ключевые слова, интервал обновления,
 * уведомления. Хранятся в SharedPreferences.
 */
class SettingsStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("newsfront_settings", Context.MODE_PRIVATE)

    var refreshIntervalMinutes: Int
        get() = prefs.getInt(KEY_INTERVAL, 60)
        set(value) {
            prefs.edit().putInt(KEY_INTERVAL, value).apply()
        }

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_NOTIFICATIONS, value).apply()
        }

    var keywordsCsv: String
        get() = prefs.getString(KEY_KEYWORDS, null) ?: DEFAULT_KEYWORDS
        set(value) {
            prefs.edit().putString(KEY_KEYWORDS, value).apply()
        }

    var lastNotifyAt: Long
        get() = prefs.getLong(KEY_LAST_NOTIFY, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_NOTIFY, value).apply()
        }

    fun keywords(): List<String> =
        keywordsCsv.split(",")
            .map { it.trim().lowercase(java.util.Locale.ROOT) }
            .filter { it.isNotEmpty() }

    /** Текущий набор включённых источников (с учётом значений по умолчанию). */
    fun enabledSourceIds(defaults: List<SourceDef>): Set<String> {
        val stored = prefs.getStringSet(KEY_ENABLED, null)
            ?: return defaults.filter { it.enabledByDefault }.map { it.id }.toSet()
        return stored
    }

    fun setEnabledSourceIds(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_ENABLED, ids).apply()
    }

    /** Пользовательские RSS-источники (JSON). */
    fun customSources(): List<SourceDef> {
        val json = prefs.getString(KEY_CUSTOM, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SourceDef(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    origin = Origin.valueOf(o.getString("origin")),
                    url = o.getString("url"),
                    custom = true
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addCustomSource(source: SourceDef) {
        saveCustomSources(customSources() + source)
    }

    fun removeCustomSource(id: String) {
        saveCustomSources(customSources().filterNot { it.id == id })
    }

    private fun saveCustomSources(list: List<SourceDef>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("origin", s.origin.name)
                    .put("url", s.url)
            )
        }
        prefs.edit().putString(KEY_CUSTOM, arr.toString()).apply()
    }

    companion object {
        private const val KEY_INTERVAL = "interval"
        private const val KEY_NOTIFICATIONS = "notifications"
        private const val KEY_KEYWORDS = "keywords"
        private const val KEY_ENABLED = "enabled_ids"
        private const val KEY_CUSTOM = "custom_sources"
        private const val KEY_LAST_NOTIFY = "last_notify"

        const val DEFAULT_KEYWORDS =
            "украин,україн,росси,россия,росія,російськ,росі,путин,путін," +
                "киев,київ,donbas,донбасс,донбас,луганск,донецк,фронт,frontline," +
                "зеленск,zelensk,мобилиз,mobiliz,перемирие,ceasefire,война,війна," +
                "ukrain,russia,russian,putin,kyiv,zelensky"
    }
}
