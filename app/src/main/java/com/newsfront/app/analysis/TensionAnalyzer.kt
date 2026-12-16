package com.newsfront.app.analysis

import com.newsfront.app.data.Article
import com.newsfront.app.data.Origin
import kotlin.math.roundToInt

/** Уровень напряжённости по индексу. */
enum class Level(val label: String) {
    CALM("Спокойно"),
    ELEVATED("Повышенное напряжение"),
    HIGH("Высокое напряжение")
}

/** Сводная оценка за последние 24 часа. */
data class Assessment(
    val index: Int,
    val level: Level,
    val total24h: Int,
    /** Динамика по часам (24 значения, 0…100), [0] — 24 ч назад. */
    val trend: List<Float>,
    val originCounts: Map<Origin, Int>,
    val topArticles: List<Article>
)

/**
 * Лексический анализатор напряжённости.
 *
 * Это прозрачная оценка по ключевым словам (не ИИ-модель): считаются
 * вхождения словарей эскалации, жертв/гуманитарной тематики и
 * деэскалации/дипломатии. Результат интерпретируется как «индекс
 * напряжённости» и НЕ является новостным суждением или вердиктом.
 */
object TensionAnalyzer {

    private val ESCALATION = listOf(
        // русский
        "атака", "атак", "удар", "обстрел", "налёт", "налет", "ракет", "дрон",
        "мобилиз", "эскалац", "наступлен", "контрнаступ", "прорыв", "взрыв",
        "боев", "штурм", "захват", "сбит", "поврежд",
        // украинский
        "атака", "удар", "обстріл", "ракета", "мобілізац", "ескалац", "наступ",
        // английский
        "attack", "strike", "missile", "drone", "offensive", "mobiliz",
        "escalat", "shelling", "battle", "clash", "blast", "frontline push"
    )

    private val CASUALTIES = listOf(
        // русский / украинский
        "погибш", "жертв", "ранен", "убит", "убил", "беженц", "эвакуа",
        "evacuat", "убит", "загинув", "поранен", "цивільн",
        // английский
        "killed", "wounded", "casualt", "civilian", "refugee", "dead"
    )

    private val DEESCALATION = listOf(
        // русский
        "переговор", "мирн", "соглашен", "перемирие", "дипломат", "договоренн",
        "примирен", "урегулирован",
        // украинский
        "перемовин", "миру", "угод", "перемир'я", "дипломат",
        // английский
        "peace talk", "negotiat", "ceasefire", "truce", "diplomat",
        "agreement", "settlement"
    )

    /** Оценка напряжённости текста, 0.0 … 1.0. */
    fun score(text: String): Double {
        val t = text.lowercase()
        val escalation = countHits(t, ESCALATION)
        val casualties = countHits(t, CASUALTIES)
        val deescalation = countHits(t, DEESCALATION)
        val raw = 0.40 + 0.14 * escalation + 0.10 * casualties - 0.16 * deescalation
        return raw.coerceIn(0.0, 1.0)
    }

    fun levelOf(index: Int): Level = when {
        index < 35 -> Level.CALM
        index < 60 -> Level.ELEVATED
        else -> Level.HIGH
    }

    /** Сводная оценка по материалам за последние 24 часа. */
    fun assess(articles: List<Article>, now: Long = System.currentTimeMillis()): Assessment {
        val dayAgo = now - DAY_MS
        val recent = articles.filter { it.publishedAt >= dayAgo }

        val index = if (recent.isEmpty()) {
            0
        } else {
            (recent.map { it.tension }.average() * 100).roundToInt().coerceIn(0, 100)
        }

        // Почасовые корзины: trend[0] — 24 ч назад, trend[23] — текущий час.
        val buckets = Array(24) { mutableListOf<Double>() }
        recent.forEach { a ->
            val ageHours = ((now - a.publishedAt).coerceAtLeast(0) / HOUR_MS).toInt()
            val idx = (23 - ageHours).coerceIn(0, 23)
            buckets[idx] += a.tension
        }
        val overall = recent.map { it.tension }.average().takeIf { !it.isNaN() } ?: 0.4
        var lastKnown = overall
        val trend = buckets.map { bucket ->
            val v = if (bucket.isEmpty()) {
                lastKnown
            } else {
                bucket.average().also { lastKnown = it }
            }
            (v * 100).toFloat()
        }

        val originCounts = Origin.values().associateWith { o -> recent.count { it.origin == o } }
        val top = recent.sortedByDescending { it.tension }.take(5)

        return Assessment(
            index = index,
            level = levelOf(index),
            total24h = recent.size,
            trend = trend,
            originCounts = originCounts,
            topArticles = top
        )
    }

    private fun countHits(text: String, words: List<String>): Int {
        var hits = 0
        for (w in words) {
            if (text.contains(w)) hits++
        }
        return hits
    }

    /** Уровень для конкретного материала (по шкале tension). */
    fun levelOfTension(tension: Double): Level = levelOf((tension * 100).roundToInt())

    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private const val HOUR_MS = 60 * 60 * 1000L
}
