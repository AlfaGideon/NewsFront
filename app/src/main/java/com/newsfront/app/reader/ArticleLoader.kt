package com.newsfront.app.reader

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Загрузка полного текста статьи с сайта и извлечение читаемых абзацев.
 * Результат показывается во внутреннем читалке приложения (без перехода
 * на сторонний ресурс).
 */
object ArticleLoader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val JUNK_SELECTORS = listOf(
        "script", "style", "noscript", "iframe", "svg", "form",
        "nav", "footer", "header", "aside", "figure",
        ".share", ".sharing", ".social", ".related", ".recommend",
        ".subscribe", ".newsletter", ".advertisement", ".ads",
        ".comments", ".breadcrumb", ".menu", "[role=navigation]",
        "[role=banner]", "[role=complementary]", "[aria-hidden=true]"
    )

    private val JUNK_TEXT = Regex(
        "(?i)читайте также|подписывайтесь|реклама|share this|subscribe|sign up|" +
            "all rights reserved|cookie|чтобы не пропустить"
    )

    private val CONTENT_SELECTORS = listOf(
        "article", "main", "[role=main]",
        ".article-body", ".article__body", ".story-body",
        ".entry-content", ".post-content", ".article-content",
        ".content", "#content", ".text", ".body"
    )

    data class LoadedArticle(val paragraphs: List<String>, val note: String?)

    /** Загружает страницу и возвращает абзацы; при неудаче — [fallback]. */
    suspend fun load(url: String, fallback: String): LoadedArticle =
        withContext(Dispatchers.IO) {
            val html = fetch(url)
            val extracted = extract(html, url)
            if (extracted.paragraphs.isNotEmpty()) {
                LoadedArticle(extracted.paragraphs, null)
            } else {
                val fromFallback = splitToParagraphs(fallback)
                LoadedArticle(
                    fromFallback.ifEmpty { listOf(fallback) },
                    "Полный текст не удалось извлечь — показано описание из ленты."
                )
            }
        }

    private fun fetch(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 12; NewsFront) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "text/html,application/xhtml+xml,*/*")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: throw IOException("пустая страница")
        }
    }

    private fun extract(html: String, baseUri: String): LoadedArticle {
        val doc: Document = Jsoup.parse(html, baseUri)
        JUNK_SELECTORS.forEach { sel -> doc.select(sel).remove() }

        var root: Element? = null
        for (sel in CONTENT_SELECTORS) {
            val candidate = doc.selectFirst(sel) ?: continue
            val paras = candidate.select("p")
            if (paras.size >= 3 || (paras.size >= 1 && candidate.text().length > 800)) {
                root = candidate
                break
            }
        }
        if (root == null) root = doc.body()
        if (root == null) return LoadedArticle(emptyList(), null)

        val paragraphs = root.select("p")
            .map { it.text().trim() }
            .filter { p ->
                p.length >= 30 &&
                    !JUNK_TEXT.containsMatchIn(p) &&
                    p.split(' ').size >= 5
            }
            .distinct()

        return LoadedArticle(paragraphs, null)
    }

    private fun splitToParagraphs(text: String): List<String> =
        text.split(Regex("(?<=[.!?…])\\s+|[\\r\\n]+"))
            .map { it.trim() }
            .filter { it.length >= 30 }
}
