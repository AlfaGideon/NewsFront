package com.newsfront.app.data

/** Происхождение источника — используется для баланса освещения. */
enum class Origin(val label: String, val short: String) {
    RU("Россия", "РФ"),
    UA("Украина", "Украина"),
    WORLD("Мир", "Мир")
}

/** Описание RSS-источника. */
data class SourceDef(
    val id: String,
    val name: String,
    val origin: Origin,
    val url: String,
    val enabledByDefault: Boolean = true,
    val custom: Boolean = false
)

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
    val failedSourceIds: Set<String>,
    val newCount: Int,
    val fetchedAt: Long = System.currentTimeMillis()
)
