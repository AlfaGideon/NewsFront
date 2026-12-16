package com.newsfront.app.data

/**
 * Источники по умолчанию: российские, украинские и международные,
 * а также тематические подборки Google News.
 *
 * URL проверены автоматическим пробником (workflow Check feeds):
 * каждый источник имеет основной URL и запасные варианты — при
 * недоступности первого пробуются остальные. Если источник всё равно
 * недоступен, приложение показывает причину («HTTP 404», «таймаут» …)
 * и продолжает работу с остальными лентами.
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
            urls = listOf("https://lenta.ru/rss/news", "https://lenta.ru/rss")
        ),
        SourceDef(
            id = "interfax",
            name = "Интерфакс",
            origin = Origin.RU,
            url = "https://www.interfax.ru/rss.asp"
        ),
        SourceDef(
            id = "kommersant",
            name = "Коммерсантъ",
            origin = Origin.RU,
            url = "https://www.kommersant.ru/rss/news.rss",
            // Сайт отдаёт 403 частью IP (проверено из дата-центра) —
            // включите вручную, если лента открывается на вашем устройстве.
            enabledByDefault = false
        ),
        SourceDef(
            id = "rt",
            name = "RT (рус.)",
            origin = Origin.RU,
            url = "https://www.rt.com/rss/"
        ),
        SourceDef(
            id = "meduza",
            name = "Meduza",
            origin = Origin.RU,
            url = "https://meduza.io/rss",
            // В РФ заблокирована, вне РФ может отдавать 502 — по умолчанию выключена.
            enabledByDefault = false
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
            urls = listOf(
                "https://www.pravda.com.ua/rss/",
                "https://www.pravda.com.ua/eng/rss/"
            )
        ),
        SourceDef(
            id = "unian",
            name = "УНИАН",
            origin = Origin.UA,
            url = "https://www.unian.net/rss/"
        ),
        SourceDef(
            id = "espreso",
            name = "Еспресо",
            origin = Origin.UA,
            url = "https://espreso.tv/rss",
            // Часть IP (проверено из дата-центра) получает 403 —
            // включите вручную, если лента открывается на вашем устройстве.
            enabledByDefault = false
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
            url = "https://www.bbc.com/russian/index.xml"
        ),
        SourceDef(
            id = "bbc_world",
            name = "BBC World",
            origin = Origin.WORLD,
            url = "https://feeds.bbci.co.uk/news/world/rss.xml"
        ),
        SourceDef(
            id = "bbc_europe",
            name = "BBC Europe",
            origin = Origin.WORLD,
            url = "https://feeds.bbci.co.uk/news/world/europe/rss.xml"
        ),
        SourceDef(
            id = "sky",
            name = "Sky News",
            origin = Origin.WORLD,
            url = "https://feeds.skynews.com/feeds/rss/world.xml"
        ),
        SourceDef(
            id = "euronews_ru",
            name = "Euronews (рус.)",
            origin = Origin.WORLD,
            url = "https://ru.euronews.com/rss"
        ),

        // --- v1.3: англоязычная международка (полные тексты — через прокси-ридер) ---
        SourceDef(
            id = "guardian",
            name = "The Guardian",
            origin = Origin.WORLD,
            url = "https://www.theguardian.com/world/rss"
        ),
        SourceDef(
            id = "aljazeera",
            name = "Al Jazeera",
            origin = Origin.WORLD,
            url = "https://www.aljazeera.com/xml/rss/all.xml"
        ),
        SourceDef(
            id = "npr",
            name = "NPR News",
            origin = Origin.WORLD,
            url = "https://feeds.npr.org/1001/rss.xml"
        ),
        SourceDef(
            id = "nyt_world",
            name = "NYT — World",
            origin = Origin.WORLD,
            url = "https://rss.nytimes.com/services/xml/rss/nyt/World.xml"
        ),
        SourceDef(
            id = "cbc",
            name = "CBC News",
            origin = Origin.WORLD,
            url = "https://www.cbc.ca/webfeed/rss/rss-topstories"
        )
    )

    fun byId(id: String): SourceDef? = LIST.find { it.id == id }
}
