package com.newsfront.app.data

import android.content.Context
import com.newsfront.app.analysis.TensionAnalyzer
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest

/**
 * Загрузка и объединение новостных лент.
 *
 * - опрашивает все включённые источники параллельно;
 * - при недоступности основного URL пробует запасные ([SourceDef.urls]);
 * - фильтрует материалы по ключевым словам темы;
 * - оценивает напряжённость каждого материала;
 * - при неудаче сохраняет прежние материалы источника из кэша;
 * - возвращает краткую причину ошибки по каждому источнику.
 */
class NewsRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val settings = SettingsStore(appContext)
    private val cache = CacheStore(appContext)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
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

        val failed = java.util.Collections.synchronizedMap(mutableMapOf<String, String>())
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
                        } catch (e: Exception) {
                            failed[src.id] = describeError(e)
                        }
                    }
                }.awaitAll()
            }
        }

        // Слияние: свежие материалы + прежние материалы из недоступных источников.
        val merged = LinkedHashMap<String, Article>()
        fetched.forEach { merged.putIfAbsent(it.id, it) }
        if (failed.isNotEmpty()) {
            previous.filter { it.sourceId in failed.keys }
                .forEach { merged.putIfAbsent(it.id, it) }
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
            failedSources = failed.toMap(),
            newCount = newCount
        )
    }

    /** Пробует URL источника по очереди, пока один не отдаст валидную ленту. */
    private fun fetchAndParse(src: SourceDef): List<ParsedItem> {
        var lastError: Exception = IOException("нет URL")
        for (url in src.urls) {
            try {
                return fetchOne(url)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError
    }

    private fun fetchOne(url: String): List<ParsedItem> {
        val request = browserRequest(url)
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("пустой ответ")
            if (body.isBlank()) throw IOException("пустой ответ")
            val items = RssParser.parse(body)
            if (items.isEmpty()) throw IOException("не RSS (пустая лента)")
            return items
        }
    }

    private fun browserRequest(url: String): Request = Request.Builder()
        .url(url)
        .header(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        )
        .header("Accept", "application/rss+xml,application/atom+xml,application/xml,text/xml,*/*")
        .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
        .build()

    private fun describeError(e: Exception): String = when (e) {
        is SocketTimeoutException -> "таймаут"
        is UnknownHostException -> "нет доступа к сети"
        is SSLException -> "ошибка SSL"
        is IOException -> e.message?.take(40) ?: "ошибка сети"
        else -> e.javaClass.simpleName
    }

    private fun matchesKeywords(text: String, keywords: List<String>): Boolean {
        if (keywords.isEmpty()) return true
        val lower = text.lowercase(java.util.Locale.ROOT)
        val hasKeyword = keywords.any { lower.contains(it) }
        if (!hasKeyword) return false

        // Защита от шума: спорт/погода/сериалы/городское хозяйство
        // не должны проходить в ленту, даже если совпали со словом
        // вроде «атака» («терак в игре», «град в теплицах»).
        val hasNoise = NOISE_KEYWORDS.any { lower.contains(it) }
        if (!hasNoise) return true
        return HIGH_INTENSITY_KEYWORDS.any { lower.contains(it) }
    }

    /** Слова-шум: почти всегда означают новость вне темы конфликта. */
    private val NOISE_KEYWORDS = listOf(
        "футбол", "баскетбол", "хокке", "чемпионат", "олимпиад",
        "сериал", "фильм", "трейлер", "премьера сериала",
        "погода", "циклон", "ураган", "град",
        "теннис", "бокс",
    )

    /** Прямые военные слова: перекрывают шум («премьера сериала "Война"»). */
    private val HIGH_INTENSITY_KEYWORDS = listOf(
        "война", "війна", "обстрел", "обстріл", "shelling",
        "зеленск", "zelensk", "путин", "putin",
        "перемирие", "ceasefire", "мобилиз", "mobiliz",
        "зсу", "всу", "бахмут", "херсон", "фронт",
        "бойов", "вторжен", "invasion", "наступлен", "killed", "загинув",
    )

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
