package com.newsfront.app.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Загруженный текст статьи: абзацы + пояснение о качестве источника. */
data class LoadedArticle(
    val paragraphs: List<String>,
    val note: String? = null,
)

/**
 * Загрузка и извлечение текста статьи.
 *
 * Порядок попыток:
 *  1. прямой запрос страницы (сайт как есть), извлечение через jsoup
 *     с многослойными селекторами (article / itemprop / классы корпуса);
 *  2. прокси-ридер r.jina.ai — читает страницу на своей стороне:
 *     работает для сайтов, заблокированных из РФ (BBC, Sky) и для
 *     страниц, которые требуют JavaScript (кулдаун по доменам);
 *  3. описание из RSS (последний резерв, с пометкой).
 */
object ArticleLoader {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** Кулдауны прокси-ридера: домен → время, до которого пропускаем. */
    private val jinaCooldowns = ConcurrentHashMap<String, Long>()

    /** Загрузка текста с сайта, затем через ридер-прокси, затем из RSS. */
    suspend fun load(url: String, fallback: String): LoadedArticle = withContext(Dispatchers.IO) {
        val direct = try {
            val html = fetch(url)
            val paragraphs = extract(html, url)
            if (paragraphs.isEmpty()) throw IllegalStateException("пустая вычитка текста")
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
     * Кулдаун — по доменам (5 минут): сбой одного сайта не блокирует
     * чтение остальных.
     */
    private fun fetchViaReader(url: String): String? {
        val host = try {
            java.net.URI(url).host ?: "unknown"
        } catch (e: Exception) {
            "unknown"
        }
        val now = System.currentTimeMillis()
        if (now < (jinaCooldowns[host] ?: 0L)) return null
        return try {
            val request = Request.Builder()
                .url("https://r.jina.ai/$url")
                .header("Accept", "text/plain")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 200 && body.length > 400) {
                    jinaCooldowns.remove(host)
                    body
                } else {
                    jinaCooldowns[host] = now + 5 * 60_000
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            jinaCooldowns[host] = now + 5 * 60_000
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

    /**
     * Извлечение абзацев через jsoup: слой за слоем — от строгих
     * селекторов корпуса (article, itemprop, классы вроде b-text) до
     * всех <p> и, в крайнем случае, до разбивки текста тела по
     * предложениям. Так страницы вроде Ленты (разметка b-text)
     * не проваливаются.
     */
    private fun extract(html: String, pageUrl: String): List<String> {
        val doc = Jsoup.parse(html, pageUrl)
        doc.select(
            "script, style, noscript, svg, iframe, form, nav, header, footer, aside, " +
                ".share, .social, .subscribe, .newsletter, .cookie, .comments, .comment, " +
                ".related, .recommend, .adv, .advertisement, .banner, .widget, .menu, " +
                ".popup, .modal, .breadcrumbs, .tags",
        ).remove()

        val layers = listOf(
            "article p",
            "[itemprop=articleBody] p",
            ".b-text p",
            ".article__body p",
            ".article-body p",
            ".story-body p",
            "[class*=article] p",
            "[class*=story] p",
            "[class*=content] p",
            "[id*=content] p",
            "[id*=article] p",
        )
        var paragraphs: List<String> = emptyList()
        for (selector in layers) {
            paragraphs = doc.select(selector)
                .map { it.text().trim() }
                .filter { it.length >= 60 }
            if (paragraphs.size >= 2) break
        }
        if (paragraphs.isEmpty()) {
            paragraphs = doc.select("p").map { it.text().trim() }.filter { it.length >= 60 }
        }
        if (paragraphs.isEmpty()) {
            paragraphs = chunkText(doc.body()?.text().orEmpty())
        }

        return cleanArticle(paragraphs.distinct(), pageUrl).take(60)
    }

    /** Последний рубеж: весь текст тела → связки предложений. */
    private fun chunkText(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val sentences = text.split(Regex("(?<=[.!?…])\\s+"))
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (sentence in sentences) {
            if (current.length + sentence.length > 400 && current.length >= 120) {
                chunks += current.toString().trim()
                current.setLength(0)
            }
            current.append(sentence).append(' ')
        }
        if (current.isNotBlank()) chunks += current.toString().trim()
        return chunks.filter { it.length >= 60 }
    }

    private fun cleanArticle(paragraphs: List<String>, pageUrl: String): List<String> {
        val junk = listOf(
            "подписаться", "поделиться", "реклама", "рекомендуем", "читайте также",
            "подпишитесь", "subscribe", "newsletter", "sign up", "share",
            "advertisement", "cookie", "comments", "correction", "all rights reserved",
        )
        return paragraphs
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter {
                it.length >= 60 &&
                    !it.contains("Синхронная запись", ignoreCase = true) &&
                    !junk.any { j -> it.lowercase().contains(j) } &&
                    !it.contains("©") &&
                    !(it.length < 100 && it.contains("RSS", ignoreCase = true))
            }
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
}
