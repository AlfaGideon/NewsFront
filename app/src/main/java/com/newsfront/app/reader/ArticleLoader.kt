package com.newsfront.app.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Загруженный текст статьи: абзацы + пояснение о качестве источника. */
data class LoadedArticle(
    val paragraphs: List<String>,
    val note: String? = null,
)

/**
 * Загрузка текста статьи. Суть приложения — читать статью ВСЕГДА,
 * поэтому вместо последовательной цепочки «прямой → … → ошибка»
 * работает ГОНКА стратегий: кто первым вернул абзацы, тот и победитель.
 *
 * Стратегии (параллельно; прямой запрос — сразу, остальные с задержкой
 * 300 мс, чтобы прямой запрос успевал первым):
 *  1. direct     — прямой запрос страницы с ротацией User-Agent
 *                  (403 часто «лечится» сменой UA);
 *  2. reader     — прокси-ридер r.jina.ai (кулдаун по доменам);
 *  3. allorigins — серверное зеркало: страницу запрашивают с ЧУЖОГО IP,
 *                  поэтому твои IP-блокировки (403) не мешают;
 *  4. codetabs   — второе серверное зеркало;
 *  5. wayback    — снимок статьи из архива Wayback Machine.
 *
 * Не сработала ни одна — описание из RSS. И его нет — нейтральная
 * заметка вместо «красной» ошибки: заголовок, источник и дата на
 * экране читалки уже есть.
 */
object ArticleLoader {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    /** Серверные зеркала: получают страницу со своего IP. */
    private const val ALLORIGINS = "https://api.allorigins.win/raw?url="
    private const val CODETABS = "https://api.codetabs.com/v1/proxy/?quest="
    private const val CORSPROXY = "https://corsproxy.io/?url="

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** Кулдауны ридера: домен → время, до которого пропускаем (5 мин). */
    private val readerCooldowns = ConcurrentHashMap<String, Long>()

    /** Загрузка текста: гонка стратегий → описание из RSS → заметка. */
    suspend fun load(url: String, fallback: String): LoadedArticle =
        withContext(Dispatchers.IO) {
            val strategies = listOf(
                Strategy("direct", 8_000) { direct(url) },
                Strategy("reader", 14_000) { viaReader(url) },
                Strategy("allorigins", 12_000) { viaProxy(ALLORIGINS, url) },
                Strategy("codetabs", 12_000) { viaProxy(CODETABS, url) },
                Strategy("corsproxy", 12_000) { viaProxy(CORSPROXY, url) },
                Strategy("wayback", 16_000) { viaWayback(url) },
            )
            val winner = raceFirst(strategies)
            if (winner != null) {
                val (kind, paragraphs) = winner
                return@withContext LoadedArticle(paragraphs, noteFor(kind))
            }

            // Фолбэк: описание из ленты.
            val fromFeed = splitToParagraphs(fallback)
            if (fromFeed.isNotEmpty()) {
                return@withContext LoadedArticle(
                    fromFeed,
                    "Полный текст недоступен — показано описание из ленты.",
                )
            }
            // Ни одна стратегия не сработала и описания нет: заголовок
            // и метаданные на экране уже видны — сообщаем без «ошибки».
            throw IllegalStateException("источник не отдал текст статьи")
        }

    private data class Strategy(
        val kind: String,
        val timeoutMs: Long,
        val fetch: suspend () -> List<String>,
    )

    /**
     * Гонка: стратегии стартуют параллельно, возвращается первый
     * успешный результат; проигравшие отменяются (сетевые вызовы
     * отменяемы — через cancel() of OkHttp Call).
     */
    private suspend fun raceFirst(
        strategies: List<Strategy>,
    ): Pair<String, List<String>>? = coroutineScope {
        val channel = Channel<Pair<String, List<String>>>(Channel.UNLIMITED)
        val jobs = strategies.mapIndexed { index, strategy ->
            launch {
                if (index > 0) delay(300)
                val paragraphs = try {
                    withTimeout(strategy.timeoutMs) { strategy.fetch() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                if (paragraphs.isNotEmpty()) {
                    channel.trySend(strategy.kind to paragraphs)
                }
            }
        }
        val first = withTimeoutOrNull(17_000) { channel.receive() }
        jobs.forEach { it.cancel() }
        first
    }

    private fun noteFor(kind: String): String? = when (kind) {
        "direct" -> null
        "reader" -> "Полный текст получен через прокси-ридер."
        "allorigins", "codetabs", "corsproxy" -> "Полный текст получен через зеркало-прокси."
        "wayback" -> "Текст получен из архива Wayback Machine."
        else -> null
    }

    // ------------------------------------------------------------------
    // Стратегии
    // ------------------------------------------------------------------

    /** Прямой запрос с ротацией User-Agent (403 часто «лечится» UA). */
    private suspend fun direct(url: String): List<String> {
        var lastError: Exception? = null
        for (ua in listOf(DESKTOP_UA, MOBILE_UA)) {
            try {
                val html = fetch(url, ua)
                val paragraphs = extract(html, url)
                if (paragraphs.isNotEmpty()) return paragraphs
                lastError = IllegalStateException("пустая вычитка")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("прямой запрос не удался")
    }

    /** Прокси-ридер r.jina.ai: читает страницу на своей стороне. */
    private suspend fun viaReader(url: String): List<String> {
        val host = hostOf(url)
        val now = System.currentTimeMillis()
        if (now < (readerCooldowns[host] ?: 0L)) return emptyList()
        return try {
            val body = fetch("https://r.jina.ai/$url", DESKTOP_UA, plain = true)
            val paragraphs = if (body.length > 400) splitToParagraphs(body) else emptyList()
            if (paragraphs.isNotEmpty()) {
                readerCooldowns.remove(host)
                paragraphs
            } else {
                readerCooldowns[host] = now + 5 * 60_000
                emptyList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            readerCooldowns[host] = now + 5 * 60_000
            emptyList()
        }
    }

    /** Серверное зеркало: страницу забирают с чужого IP — 403 не мешает. */
    private suspend fun viaProxy(template: String, url: String): List<String> {
        val target = template + URLEncoder.encode(url, "UTF-8")
        val html = fetch(target, DESKTOP_UA)
        val paragraphs = extract(html, url)
        if (paragraphs.isEmpty()) throw IllegalStateException("зеркало не вернуло текст")
        return paragraphs
    }

    /** Снимок статьи из архива Wayback Machine. */
    private suspend fun viaWayback(url: String): List<String> {
        val api = "https://archive.org/wayback/available?url=" +
            URLEncoder.encode(url, "UTF-8")
        val json = fetch(api, DESKTOP_UA, plain = true)
        val snapshot = Regex("\"url\":\"(https://web\\.archive\\.org/web/\\d+[^\"]*)\"")
            .find(json)?.groupValues?.get(1)
            ?: throw IllegalStateException("в архиве нет снимка")
        // Снимок «как есть», без панели Wayback: <ts>id_/<оригинал>.
        val clean = snapshot.replaceFirst(Regex("/web/(\\d+)/"), "/web/$1id_/")
        val html = fetch(clean, DESKTOP_UA)
        val paragraphs = extract(html, url)
        if (paragraphs.isEmpty()) throw IllegalStateException("снимок пуст")
        return paragraphs
    }

    // ------------------------------------------------------------------
    // Сетевые примитивы и извлечение текста
    // ------------------------------------------------------------------

    private fun hostOf(url: String): String = try {
        java.net.URI(url).host ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }

    /**
     * Отменяемый HTTP-запрос: OkHttp enqueue, при отмене корутины
     * Call.cancel() — сокет закрывается, гонка не зависает.
     */
    private suspend fun fetch(
        target: String,
        userAgent: String,
        plain: Boolean = false,
    ): String = suspendCancellableCoroutine { cont ->
        val request = Request.Builder()
            .url(target)
            .header("User-Agent", userAgent)
            .header(
                "Accept",
                if (plain) "text/plain,*/*" else "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            )
            .header("Accept-Language", "ru,uk;q=0.9,en;q=0.8")
            .get()
            .build()
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) throw IllegalStateException("HTTP ${it.code}")
                        val body = it.body?.string() ?: throw IllegalStateException("пустое тело")
                        if (!plain && (
                                body.contains("<rss", ignoreCase = true) ||
                                body.contains("<feed", ignoreCase = true) ||
                                body.contains("<?xml", ignoreCase = true)
                            )
                        ) {
                            throw IllegalStateException("rss-фид вместо статьи")
                        }
                        if (cont.isActive) cont.resume(body)
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
        })
    }

    /**
     * Извлечение абзацев через jsoup: слой за слоем — от строгих
     * селекторов корпуса (article, itemprop, классы вроде b-text) до
     * всех <p> и, в крайнем случае, до разбивки текста тела по
     * предложениям.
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

    /** Текст ридера (Markdown) → список абзацев. */
    private fun splitToParagraphs(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        var body = text
        val marker = "Markdown Content:"
        val idx = body.indexOf(marker)
        if (idx >= 0) body = body.substring(idx + marker.length)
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
}
