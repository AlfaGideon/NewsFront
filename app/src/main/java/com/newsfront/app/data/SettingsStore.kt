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

    /** Язык читателя: куда переводить статьи (ru / uk / en). */
    var readerLang: String
        get() = prefs.getString(KEY_READER_LANG, null) ?: "ru"
        set(value) {
            prefs.edit().putString(KEY_READER_LANG, value).apply()
        }

    /** Автоматически переводить статьи на язык читателя при открытии. */
    var autoTranslate: Boolean
        get() = prefs.getBoolean(KEY_AUTO_TRANSLATE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_TRANSLATE, value).apply()
        }

    fun keywords(): List<String> =
        keywordsCsv.split(",")
            .map { it.trim().lowercase(java.util.Locale.ROOT) }
            .filter { it.isNotEmpty() }

    /**
     * Текущий набор включённых источников (с учётом значений по умолчанию).
     * При обновлении со схемы v1 выполняется миграция: добавляются новые
     * источники, удаляются больше не существующие и Meduza (по умолчанию
     * выключена — в РФ заблокирована).
     */
    fun enabledSourceIds(defaults: List<SourceDef>): Set<String> {
        migrateEnabledIfNeeded(defaults)
        val stored = prefs.getStringSet(KEY_ENABLED, null)
            ?: return defaults.filter { it.enabledByDefault }.map { it.id }.toSet()
        return stored
    }

    private fun migrateEnabledIfNeeded(defaults: List<SourceDef>) {
        val version = prefs.getInt(KEY_ENABLED_VERSION, 1)
        if (version >= 2) return
        val stored = prefs.getStringSet(KEY_ENABLED, null)
        if (stored != null) {
            val currentIds = defaults.map { it.id }.toSet()
            val newIds = setOf("interfax", "euronews_ru", "bbc_europe")
            val disabledByPolicy = setOf("meduza")
            val migrated = stored
                .filter { it in currentIds && it !in disabledByPolicy }
                .toMutableSet()
            migrated += newIds.intersect(currentIds)
            prefs.edit().putStringSet(KEY_ENABLED, migrated).apply()
        }
        prefs.edit().putInt(KEY_ENABLED_VERSION, 2).apply()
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
        private const val KEY_ENABLED_VERSION = "enabled_version"
        private const val KEY_READER_LANG = "reader_lang"
        private const val KEY_AUTO_TRANSLATE = "auto_translate"

        const val DEFAULT_KEYWORDS =
            "украин,україн,росси,россия,росія,російськ,росі,путин,путін," +
                "киев,київ,donbas,донбасс,донбас,луганск,донецк,фронт,frontline," +
                "зеленск,zelensk,мобилиз,mobiliz,перемирие,ceasefire,война,війна," +
                "ukrain,russia,russian,putin,kyiv,zelensky"
    }
}
