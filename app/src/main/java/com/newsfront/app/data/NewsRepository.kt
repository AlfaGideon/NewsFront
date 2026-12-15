package com.newsfront.app.data

import android.content.Context
import com.newsfront.app.analysis.TensionAnalyzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Загрузка и объединение новостных лент.
 *
 * - опрашивает все включённые источники параллельно;
 * - фильтрует материалы по ключевым словам темы;
 * - оценивает напряжённость каждого материала;
 * - при недоступности источника сохраняет его прежние материалы из кэша;
 * - результат пишет в офлайн-кэш.
 */
class NewsRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val settings = SettingsStore(appContext)
    private val cache = CacheStore(appContext)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    /** Все источники: встроенные + пользовательские. */
    fun allSources(): List<SourceDef> = DefaultSources.LIST + settings.customSources()

    /** Материалы из кэша (для мгновенного показа при запуске). */
    fun loadCached(): List<Article> = cache.load()

    /** Обновляет все включённые источники. */
    suspend fun refresh(): FeedResult = withContext(Dispatchers.IO) {
        val sources = allSources()
        val enabledIds = settings.enabledSourceIds(sources)
        val enabled = sources.filter { it.id in enabledIds }
        val keywords = settings.keywords()
        val previous = cache.load()
        val previousIds = previous.mapTo(HashSet()) { it.id }

        val failedIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val fetched = java.util.Collections.synchronizedList(mutableListOf<Article>())

        if (enabled.isNotEmpty()) {
            coroutineScope {
                enabled.map { src ->
                    async {
                        try {
                            val items = fetchAndParse(src)
                            for (item in items) {
                                val plainTitle = item.title
                                val text = "$plainTitle ${item.description}"
                                if (!matchesKeywords(text, keywords)) continue

                                var displayTitle = plainTitle
                                val srcName = item.sourceName
                                if (srcName != null && displayTitle.endsWith(" - $srcName")) {
                                    displayTitle = displayTitle.removeSuffix(" - $srcName").trim()
                                }

                                fetched += Article(
                                    id = sha1(item.link),
                                    title = displayTitle,
                                    link = item.link,
                                    snippet = item.description.take(300),
                                    sourceName = srcName?.takeIf { it.isNotBlank() } ?: src.name,
                                    sourceId = src.id,
                                    origin = src.origin,
                                    publishedAt = item.publishedAt
                                        ?: (System.currentTimeMillis() - HOUR_MS),
                                    tension = TensionAnalyzer.score("$displayTitle. ${item.description}")
                                )
                            }
                        } catch (_: Exception) {
                            failedIds += src.id
                        }
                    }
                }.awaitAll()
            }
        }

        // Слияние: свежие материалы + прежние материалы из недоступных источников.
        val merged = LinkedHashMap<String, Article>()
        fetched.forEach { merged.putIfAbsent(it.id, it) }
        if (failedIds.isNotEmpty()) {
            previous.filter { it.sourceId in failedIds }.forEach { merged.putIfAbsent(it.id, it) }
        }

        val now = System.currentTimeMillis()
        val articles = merged.values
            .filter { it.publishedAt > now - MAX_AGE_MS }
            .sortedByDescending { it.publishedAt }
            .take(MAX_ARTICLES)

        val newCount = fetched.count { it.id !in previousIds }
        cache.save(articles)

        FeedResult(
            articles = articles,
            failedSourceIds = failedIds.toSet(),
            newCount = newCount
        )
    }

    private fun fetchAndParse(src: SourceDef): List<ParsedItem> {
        val request = Request.Builder()
            .url(src.url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 12) NewsFront/1.0 (+rss-reader)"
            )
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("empty body")
            if (body.isBlank()) throw IOException("empty body")
            return RssParser.parse(body)
        }
    }

    private fun matchesKeywords(text: String, keywords: List<String>): Boolean {
        if (keywords.isEmpty()) return true
        val lower = text.lowercase(java.util.Locale.ROOT)
        return keywords.any { lower.contains(it) }
    }

    private fun sha1(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_ARTICLES = 800
        private const val MAX_AGE_MS = 10L * 24 * 60 * 60 * 1000
        private const val HOUR_MS = 60L * 60 * 1000

        @Volatile
        private var instance: NewsRepository? = null

        fun getInstance(context: Context): NewsRepository =
            instance ?: synchronized(this) {
                instance ?: NewsRepository(context.applicationContext).also { instance = it }
            }
    }
}
