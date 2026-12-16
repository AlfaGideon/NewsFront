package com.newsfront.app.reader

import androidx.core.text.HtmlCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.concurrent.TimeUnit

/** Загруженный текст статьи: параграфы + пояснение о качестве источника. */
data class LoadedArticle(
    val paragraphs: List<String>,
    val note: String? = null,
)

/**
 * Загрузка и извлечение текста статьи.
 *
 * Порядок попыток:
 *  1. прямой запрос страницы (сайт как есть);
 *  2. прокси-ридер r.jina.ai — читает страницу на своей стороне:
 *     работает для сайтов, заблокированных из РФ (BBC, Sky), и для
 *     страниц, которые требуют JavaScript;
 *  3. описание из RSS (последний резерв, с пометкой).
 */
object ArticleLoader {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val jinaCooldownUntil = java.util.concurrent.atomic.AtomicLong(0)

    /** Загрузка текста с сайта, затем через ридер-прокси, затем из RSS. */
    suspend fun load(url: String, fallback: String): LoadedArticle = withContext(Dispatchers.IO) {
        val direct = try {
            val html = fetch(url)
            val paragraphs = extract(html, url)
            if (paragraphs.isEmpty()) throw IllegalStateException("empty extraction")
            LoadedArticle(paragraphs, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

        if (direct != null) return@withContext direct

        // Фолбэк 1: прокси-ридер.
        val viaReader = fetchViaReader(url)
        if (!viaReader.isNullOrEmpty()) {
            val paragraphs = splitToParagraphs(viaReader)
            if (paragraphs.isNotEmpty()) {
                return@withContext LoadedArticle(
                    paragraphs,
                    "Полный текст получен через прокси-ридер.",
                )
            }
        }

        // Фолбэк 2: описание из RSS.
        val fromFeed = splitToParagraphs(fallback)
        if (fromFeed.isNotEmpty()) {
            return@withContext LoadedArticle(
                fromFeed,
                "Полный текст недоступен — показано описание из ленты.",
            )
        }
        throw IllegalStateException("не удалось получить текст статьи")
    }

    /**
     * Прокси-ридер: https://r.jina.ai/<url> возвращает текст статьи.
     * Если запрос не прошёл — глобальная пауза 10 минут, чтобы не
     * ждать таймаут на каждой статье.
     */
    private fun fetchViaReader(url: String): String? {
        if (System.currentTimeMillis() < jinaCooldownUntil.get()) return null
        return try {
            val request = Request.Builder()
                .url("https://r.jina.ai/$url")
                .header("Accept", "text/plain")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 200 && body.length > 400) {
                    body
                } else {
                    jinaCooldownUntil.set(System.currentTimeMillis() + 10 * 60_000)
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            jinaCooldownUntil.set(System.currentTimeMillis() + 10 * 60_000)
            null
        }
    }

    /** Текст ридера (Markdown) → список абзацев. */
    private fun splitToParagraphs(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        var body = text
        val marker = "Markdown Content:"
        val idx = body.indexOf(marker)
        if (idx >= 0) body = body.substring(idx + marker.length)
        // Убираем markdown-разметку ссылок и картинок, заголовки.
        body = body.replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
        body = body.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        return body
            .split(Regex("\n{2,}"))
            .map { line ->
                line.lines()
                    .filter { !it.startsWith("#") && !it.startsWith(">") }
                    .joinToString(" ")
                    .replace(Regex("[*`_]+"), "")
                    .trim()
            }
            .filter { it.length >= 60 && !it.startsWith("Title:") && !it.startsWith("URL Source:") }
            .take(60)
    }

    private fun fetch(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "ru,uk;q=0.9,en;q=0.8")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = response.body?.string() ?: throw IllegalStateException("empty body")
            if (body.contains("<rss", ignoreCase = true) ||
                body.contains("<feed", ignoreCase = true) ||
                body.contains("<?xml", ignoreCase = true)
            ) {
                throw IllegalStateException("rss-фид вместо статьи")
            }
            return body
        }
    }

    private fun extract(html: String, pageUrl: String): List<String> {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(html.reader())

        val buffer = StringBuilder()
        var insideArticle = false
        var skipDepth = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase()
                    if (name == "script" || name == "style" || name == "noscript") skipDepth++
                    if (skipDepth == 0) {
                        val cls = parser.getAttributeValue(null, "class").orEmpty()
                        val id = parser.getAttributeValue(null, "id").orEmpty()
                        val looksArticle =
                            name == "article" ||
                                id.contains("content", ignoreCase = true) ||
                                id.contains("article", ignoreCase = true) ||
                                cls.contains("article", ignoreCase = true) ||
                                cls.contains("content", ignoreCase = true) ||
                                cls.contains("story", ignoreCase = true) ||
                                cls.contains("entry-content", ignoreCase = true) ||
                                cls.contains("body", ignoreCase = true)
                        if (looksArticle) insideArticle = true
                        if (insideArticle && name == "p") buffer.append('\n')
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase()
                    if (skipDepth > 0 && (name == "script" || name == "style" || name == "noscript")) {
                        skipDepth--
                    } else if (skipDepth == 0 && name == "p") {
                        buffer.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (skipDepth == 0) {
                        val text = parser.text ?: ""
                        buffer.append(
                            HtmlCompat.fromHtml(text, HtmlCompat.FROM_HTML_MODE_COMPACT),
                        )
                    }
                }
            }
            event = parser.next()
        }

        return splitToParagraphs(buffer.toString())
            .filterNot { it.length < 60 }
            .let { cleanArticle(it, pageUrl) }
            .take(60)
    }

    private fun cleanArticle(paragraphs: List<String>, pageUrl: String): List<String> {
        val domain = pageUrl.substringAfter("://").substringBefore("/").removePrefix("www.")
        val tail = domain.split('.').firstOrNull().orEmpty()
        val junk = listOf("подписаться", "поделиться", "реклама", "рекомендуем", "читайте также",
            "читайте также", "subscribe", "newsletter", "sign up", "share", "advertisement",
            "cookie", "comments", "correction", "all rights reserved")
        return paragraphs
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter {
                it.length >= 60 &&
                    !it.contains("Синхронная запись", ignoreCase = true) &&
                    !it.contains("подпишитесь", ignoreCase = true) &&
                    !junk.any { j -> it.lowercase().contains(j) } &&
                    !it.contains("©", ignoreCase = true) &&
                    !(tail.length in 2..12 && it.contains("BBC", ignoreCase = false) && it.length < 120) &&
                    !(it.length < 100 && it.contains("RSS", ignoreCase = true))
            }
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
}
