package com.newsfront.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Офлайн-кэш материалов: JSON-файл во внутренней папке приложения.
 * Позволяет читать ленту без сети и сохранять материалы
 * из временно недоступных источников.
 */
class CacheStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "articles_cache.json")

    fun load(): List<Article> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { i ->
                try {
                    val o = arr.getJSONObject(i)
                    Article(
                        id = o.getString("id"),
                        title = o.getString("title"),
                        link = o.getString("link"),
                        snippet = o.optString("snippet"),
                        sourceName = o.getString("sourceName"),
                        sourceId = o.optString("sourceId"),
                        origin = Origin.valueOf(o.getString("origin")),
                        publishedAt = o.getLong("publishedAt"),
                        tension = o.getDouble("tension")
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(articles: List<Article>) {
        try {
            val arr = JSONArray()
            articles.forEach { a ->
                arr.put(
                    JSONObject()
                        .put("id", a.id)
                        .put("title", a.title)
                        .put("link", a.link)
                        .put("snippet", a.snippet)
                        .put("sourceName", a.sourceName)
                        .put("sourceId", a.sourceId)
                        .put("origin", a.origin.name)
                        .put("publishedAt", a.publishedAt)
                        .put("tension", a.tension)
                )
            }
            file.writeText(arr.toString())
        } catch (_: Exception) {
            // кэш — вторичен, ошибки записи не критичны
        }
    }
}
