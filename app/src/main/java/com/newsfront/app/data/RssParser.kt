package com.newsfront.app.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Один элемент RSS/Atom-ленты до фильтрации и оценки. */
data class ParsedItem(
    val title: String,
    val link: String,
    val description: String,
    val sourceName: String?,
    val publishedAt: Long?
)

/**
 * Минималистичный парсер RSS 2.0 и Atom без сторонних зависимостей.
 * Понимает CDATA, Google News (<source>) и самозакрывающиеся <link href=…/>.
 */
object RssParser {

    fun parse(xml: String): List<ParsedItem> {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        val items = mutableListOf<ParsedItem>()
        var inItem = false
        var title = ""
        var link = ""
        var desc = ""
        var sourceName: String? = null
        var dateStr = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase(Locale.ROOT)
                    if (name == "item" || name == "entry") {
                        inItem = true
                        title = ""
                        link = ""
                        desc = ""
                        sourceName = null
                        dateStr = ""
                    } else if (inItem) {
                        when (name) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                if (href != null) {
                                    if (link.isEmpty()) link = href.trim()
                                } else {
                                    link = parser.nextText().trim()
                                }
                            }
                            "description", "summary", "content", "encoded" ->
                                if (desc.isEmpty()) desc = parser.nextText()
                            "pubdate", "date", "published", "updated" ->
                                if (dateStr.isEmpty()) dateStr = parser.nextText().trim()
                            "source" -> {
                                val s = parser.nextText().trim()
                                if (s.isNotEmpty()) sourceName = s
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase(Locale.ROOT)
                    if (inItem && (name == "item" || name == "entry")) {
                        if (title.isNotEmpty() && link.isNotEmpty()) {
                            items += ParsedItem(
                                title = title,
                                link = link,
                                description = stripHtml(desc),
                                sourceName = sourceName,
                                publishedAt = parseDate(dateStr)
                            )
                        }
                        inItem = false
                    }
                }
            }
            event = parser.next()
        }
        return items
    }

    /** Убирает HTML-теги и типовые сущности из описания. */
    fun stripHtml(input: String): String {
        var t = input.replace(Regex("<[^>]+>"), " ")
        t = t.replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace(Regex("&#\\d+;"), " ")
            .replace(Regex("&[a-zA-Z]+;"), " ")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    /** Пробует несколько типовых форматов дат: RFC 822 и ISO 8601. */
    fun parseDate(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val formats = listOf(
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH),
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.ENGLISH),
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ENGLISH).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            },
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ENGLISH),
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH)
        )
        for (f in formats) {
            try {
                f.parse(s)?.let { return it.time }
            } catch (_: Exception) {
                // пробуем следующий формат
            }
        }
        return null
    }
}
