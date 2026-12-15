package com.newsfront.app.data

/**
 * Источники по умолчанию: российские, украинские и международные,
 * а также тематические подборки Google News.
 *
 * Лента каждого источника независима: если какой-то источник недоступен,
 * приложение просто показывает пометку об ошибке и продолжает работу
 * с остальными.
 */
object DefaultSources {

    val LIST: List<SourceDef> = listOf(
        // --- Российские ---
        SourceDef(
            id = "gnews_ru",
            name = "Google News (RU)",
            origin = Origin.RU,
            url = "https://news.google.com/rss/search?q=%D1%83%D0%BA%D1%80%D0%B0%D0%B8%D0%BD%D0%B0%20%D1%80%D0%BE%D1%81%D1%81%D0%B8%D1%8F%20%D0%B2%D0%BE%D0%B9%D0%BD%D0%B0&hl=ru&gl=RU&ceid=RU:ru"
        ),
        SourceDef(
            id = "lenta",
            name = "Лента.ру",
            origin = Origin.RU,
            url = "https://lenta.ru/rss/news"
        ),
        SourceDef(
            id = "meduza",
            name = "Meduza",
            origin = Origin.RU,
            url = "https://meduza.io/rss"
        ),
        SourceDef(
            id = "kommersant",
            name = "Коммерсантъ",
            origin = Origin.RU,
            url = "https://www.kommersant.ru/rss/news.rss"
        ),
        SourceDef(
            id = "tass",
            name = "ТАСС",
            origin = Origin.RU,
            url = "https://tass.ru/rss/v2"
        ),
        SourceDef(
            id = "rt",
            name = "RT (рус.)",
            origin = Origin.RU,
            url = "https://www.rt.com/rss/"
        ),

        // --- Украинские ---
        SourceDef(
            id = "gnews_uk",
            name = "Google News (UA)",
            origin = Origin.UA,
            url = "https://news.google.com/rss/search?q=%D0%A3%D0%BA%D1%80%D0%B0%D1%97%D0%BD%D0%B0%20%D0%B2%D1%96%D0%B9%D0%BD%D0%B0&hl=uk&gl=UA&ceid=UA:uk"
        ),
        SourceDef(
            id = "pravda_ua",
            name = "Украинская правда",
            origin = Origin.UA,
            url = "https://www.pravda.com.ua/rss/"
        ),
        SourceDef(
            id = "unian",
            name = "УНИАН",
            origin = Origin.UA,
            url = "https://www.unian.net/rss/rus/news.rus.xml"
        ),
        SourceDef(
            id = "liga",
            name = "Liga.net",
            origin = Origin.UA,
            url = "https://www.liga.net/news.xml"
        ),

        // --- Международные ---
        SourceDef(
            id = "gnews_en",
            name = "Google News (EN)",
            origin = Origin.WORLD,
            url = "https://news.google.com/rss/search?q=Ukraine%20Russia%20war&hl=en&gl=US&ceid=US:en"
        ),
        SourceDef(
            id = "bbc_ru",
            name = "BBC News (рус.)",
            origin = Origin.WORLD,
            url = "https://www.bbc.com/russian/rss.xml"
        ),
        SourceDef(
            id = "bbc_world",
            name = "BBC World",
            origin = Origin.WORLD,
            url = "https://feeds.bbci.co.uk/news/world/rss.xml"
        ),
        SourceDef(
            id = "dw_ru",
            name = "Deutsche Welle (рус.)",
            origin = Origin.WORLD,
            url = "https://rss.dw.com/rdf/rss-ru"
        ),
        SourceDef(
            id = "sky",
            name = "Sky News",
            origin = Origin.WORLD,
            url = "https://feeds.skynews.com/feeds/rss/world.xml"
        ),
        SourceDef(
            id = "france24_ru",
            name = "France 24 (рус.)",
            origin = Origin.WORLD,
            url = "https://www.france24.com/ru/rss"
        )
    )

    fun byId(id: String): SourceDef? = LIST.find { it.id == id }
}
