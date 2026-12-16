package com.newsfront.app.data

/** Происхождение источника — используется для баланса освещения. */
enum class Origin(val label: String, val short: String) {
    RU("Россия", "РФ"),
    UA("Украина", "Украина"),
    WORLD("Мир", "Мир")
}

/**
 * Описание RSS-источника. [urls] — основной URL и запасные варианты:
 * при недоступности первого пробуются остальные (обход 404/redirect).
 */
data class SourceDef(
    val id: String,
    val name: String,
    val origin: Origin,
    val urls: List<String>,
    val enabledByDefault: Boolean = true,
    val custom: Boolean = false
) {
    constructor(
        id: String,
        name: String,
        origin: Origin,
        url: String,
        enabledByDefault: Boolean = true,
        custom: Boolean = false
    ) : this(id, name, origin, listOf(url), enabledByDefault, custom)

    val url: String get() = urls.first()
}

/** Новостной материал. */
data class Article(
    val id: String,
    val title: String,
    val link: String,
    val snippet: String,
    val sourceName: String,
    val sourceId: String,
    val origin: Origin,
    val publishedAt: Long,
    /** Оценка напряжённости текста, 0.0 (спокойно) … 1.0 (резко негативное). */
    val tension: Double
)

/** Результат обновления ленты. */
data class FeedResult(
    val articles: List<Article>,
    /** id источника → краткая причина ошибки («HTTP 404», «таймаут» …). */
    val failedSources: Map<String, String>,
    val newCount: Int,
    val fetchedAt: Long = System.currentTimeMillis()
)
