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

    var lastNotifyAt: Long
        get() = prefs.getLong(KEY_LAST_NOTIFY, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_NOTIFY, value).apply()
        }

    /** Язык читателя: куда переводить статьи (ru / uk / en). */
    var readerLang: String
        get() {
            migrateReaderLang()
            return prefs.getString(KEY_READER_LANG, null) ?: "ru"
        }
        set(value) {
            prefs.edit().putString(KEY_READER_LANG, value).apply()
        }

    /**
     * Миграция языка читателя: в v1.2 явная настройка ещё не была
     * выставлена, дефолт — русский. Если вдруг лежит старое значение
     * «auto» — сбрасываем.
     */
    private fun migrateReaderLang() {
        val stored = prefs.getString(KEY_READER_LANG, null)
        if (stored != null && stored !in setOf("ru", "uk", "en")) {
            prefs.edit().remove(KEY_READER_LANG).apply()
        }
    }

    /** Автоматически переводить статьи на язык читателя при открытии. */
    var autoTranslate: Boolean
        get() = prefs.getBoolean(KEY_AUTO_TRANSLATE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_TRANSLATE, value).apply()
        }

    var keywordsCsv: String
        get() {
            migrateKeywords()
            return prefs.getString(KEY_KEYWORDS, null) ?: DEFAULT_KEYWORDS
        }
        set(value) {
            prefs.edit().putString(KEY_KEYWORDS, value).apply()
        }

    /**
     * Миграция ключевых слов v1→v2: старый список пропускал всё,
     * где упоминалась страна («в России построили дорогу…»).
     * Если пользователь не редактировал список — переходим на новый,
     * высокоточный.
     */
    private fun migrateKeywords() {
        val version = prefs.getInt(KEY_KEYWORDS_VERSION, 1)
        if (version >= 2) return
        val stored = prefs.getString(KEY_KEYWORDS, null)
        if (stored != null && stored.trim() == OLD_DEFAULT_KEYWORDS) {
            prefs.edit().remove(KEY_KEYWORDS).apply()
        }
        prefs.edit().putInt(KEY_KEYWORDS_VERSION, 2).apply()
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
        val stored = prefs.getStringSet(KEY_ENABLED, null)
        if (stored != null) {
            val currentIds = defaults.map { it.id }.toSet()
            var migrated = stored.filter { it in currentIds }.toMutableSet()
            if (version < 2) {
                // v1→v2: заменяем удалённые id, убираем Meduza по умолчанию.
                migrated = stored
                    .filter { it in currentIds && it != "meduza" }
                    .toMutableSet()
                migrated += setOf("interfax", "euronews_ru", "bbc_europe")
                    .intersect(currentIds)
            }
            if (version < 3) {
                // v2→v3: добавляем новые международные источники.
                migrated = migrated.filter { it in currentIds }.toMutableSet()
                migrated += V3_NEW_SOURCE_IDS.intersect(currentIds)
            }
            if (migrated != stored) {
                prefs.edit().putStringSet(KEY_ENABLED, migrated).apply()
            }
        }
        if (version < 3) {
            prefs.edit().putInt(KEY_ENABLED_VERSION, 3).apply()
        }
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
        private const val KEY_KEYWORDS_VERSION = "keywords_version"

        /** Источники, добавляемые миграцией enabled_version 2→3 (v1.3). */
        private val V3_NEW_SOURCE_IDS = setOf(
            "guardian", "aljazeera", "npr", "nyt_world", "cbc",
        )

        /** Список ключевых слов по умолчанию v1 (широкий — ловил и «россия»). */
        private const val OLD_DEFAULT_KEYWORDS =
            "украин,україн,росси,россия,росія,російськ,росі,путин,путін," +
                "киев,київ,donbas,донбасс,донбас,луганск,донецк,фронт,frontline," +
                "зеленск,zelensk,мобилиз,mobiliz,перемирие,ceasefire,война,війна," +
                "ukrain,russia,russian,putin,kyiv,zelensky"

        /**
         * Список v2 — высокая точность: военные и ключевые события конфликта.
         * Без «голых» названий стран («россия», «украина»), которые пропускали
         * бы новости про дороги и городское хозяйство.
         */
        const val DEFAULT_KEYWORDS =
            "война,війна,ukraine war,russia war,war in,обстрел,обстріл,shelling," +
                "атака,attack,ракет,ракета,missile,airstrike,дрон,бпла,drone," +
                "фронт,frontline,воен,військов,military,мобилиз,мобілізац,mobiliz," +
                "минобороны,міноборони,зсу,всу,afu,збройн," +
                "зеленск,zelensk,путин,putin,переговор,negotiat," +
                "перемирие,перемир'я,ceasefire,truce,санкц,sanction," +
                "погибш,загинув,killed,wounded,ранен,поранен,жертв,casualt," +
                "беженц,refugee,эвакуа,evacuat,взрыв,blast,штурм,боев,боевые,fighting," +
                "invasion,интервенц,вторжен,оккуп,окупац,occupation," +
                "наступлен,наступальн,offensive,ядерн,nuclear,нато,nato," +
                "полон,пленн,артиллер,artiller," +
                "киев,київ,kyiv,donbas,донбасс,донбас,луганск,luhansk,донецк,donetsk," +
                "харьков,kharkiv,крым,crimea,севастопол," +
                "бахмут,bakhmut,авдеевк,avdiivka,херсон,kherson," +
                "запорож,zaporizh,мариупол,mariupol,белгород,belgorod"
    }
}
