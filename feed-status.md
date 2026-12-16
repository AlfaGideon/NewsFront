# Отчёт по RSS-лентам

## Источники приложения

| id | url | status | items | ошибка | сек |
|---|---|---|---|---|---|
| gnews_ru | https://news.google.com/rss/search?q=%D1%83%D0%BA%D1%80%D0%B0%D0%B8%D0%BD%D0%B0%20%D1%80%D0%BE%D1%81%D1%81%D0%B8%D1%8F%20%D0%B2%D0%BE%D0%B9%D0%BD%D0%B0&hl=ru&gl=RU&ceid=RU:ru | OK 200 | 100 |  | 0.7 |
| lenta | https://www.interfax.ru/rss.asp | OK 200 | 25 |  | 1.4 |
| kommersant | https://www.kommersant.ru/rss/news.rss | FAIL 403 | 0 | HTTP 403 | 0.5 |
| rt | https://www.rt.com/rss/ | OK 200 | 100 |  | 3.0 |
| meduza | https://meduza.io/rss | FAIL 502 | 0 | HTTP 502 | 0.7 |
| gnews_uk | https://news.google.com/rss/search?q=%D0%A3%D0%BA%D1%80%D0%B0%D1%97%D0%BD%D0%B0%20%D0%B2%D1%96%D0%B9%D0%BD%D0%B0&hl=uk&gl=UA&ceid=UA:uk | OK 200 | 101 |  | 0.6 |
| pravda_ua | https://www.unian.net/rss/ | OK 200 | 100 |  | 0.9 |
| espreso | https://espreso.tv/rss | FAIL 403 | 0 | HTTP 403 | 0.0 |
| gnews_en | https://news.google.com/rss/search?q=Ukraine%20Russia%20war&hl=en&gl=US&ceid=US:en | OK 200 | 102 |  | 0.6 |
| bbc_ru | https://www.bbc.com/russian/index.xml | OK 200 | 39 |  | 0.4 |
| bbc_world | https://feeds.bbci.co.uk/news/world/rss.xml | OK 200 | 31 |  | 0.1 |
| bbc_europe | https://feeds.bbci.co.uk/news/world/europe/rss.xml | OK 200 | 27 |  | 0.2 |
| sky | https://feeds.skynews.com/feeds/rss/world.xml | OK 200 | 10 |  | 0.1 |
| euronews_ru | https://ru.euronews.com/rss | OK 200 | 50 |  | 0.1 |
| guardian | https://www.theguardian.com/world/rss | OK 200 | 45 |  | 0.1 |
| aljazeera | https://www.aljazeera.com/xml/rss/all.xml | OK 200 | 25 |  | 0.2 |
| npr | https://feeds.npr.org/1001/rss.xml | OK 200 | 10 |  | 0.1 |
| nyt_world | https://rss.nytimes.com/services/xml/rss/nyt/World.xml | OK 200 | 56 |  | 0.1 |
| cbc | https://www.cbc.ca/webfeed/rss/rss-topstories | OK 200 | 20 |  | 0.1 |

## Кандидаты РФ

| id | url | status | items | ошибка | сек |
|---|---|---|---|---|---|
| kommersant-rl | https://www.kommersant.ru/rss/news.rss | FAIL 403 | 0 | HTTP 403 | 1.2 |
| meduza-rl | https://meduza.io/rss | FAIL 502 | 0 | HTTP 502 | 0.6 |

## Кандидаты UA

| id | url | status | items | ошибка | сек |
|---|---|---|---|---|---|
| espreso-rl | https://espreso.tv/rss | FAIL 403 | 0 | HTTP 403 | 0.0 |

## Кандидаты мир

| id | url | status | items | ошибка | сек |
|---|---|---|---|---|---|
| f24-ru-rl | https://www.france24.com/ru/rss | FAIL 404 | 0 | HTTP 404 | 0.1 |
| ap-rl | https://apnews.com/hub/ap-top-news.rss | FAIL 403 | 0 | HTTP 403 | 0.0 |
| currenttime-rl | https://www.currenttime.tv/rss | FAIL 403 | 0 | HTTP 403 | 0.0 |
| guardian | https://www.theguardian.com/world/rss | OK 200 | 45 |  | 0.0 |
| aljazeera | https://www.aljazeera.com/xml/rss/all.xml | OK 200 | 25 |  | 0.1 |
| npr | https://feeds.npr.org/1001/rss.xml | OK 200 | 10 |  | 0.0 |
| nyt-world | https://rss.nytimes.com/services/xml/rss/nyt/World.xml | OK 200 | 56 |  | 0.0 |
| cbc | https://www.cbc.ca/webfeed/rss/rss-topstories | OK 200 | 20 |  | 0.0 |
| gdelt-a | https://api.gdeltproject.org/api/v2/rss/summary?query=ukrain%20OR%20russia%20war&format=rss | FAIL 0 | 0 | URLError: <urlopen error _ssl.c:1063: The handshake operation timed out> | 15.0 |
| gdelt-b | https://api.gdeltproject.org/api/v2/rss/summary?query=(ukrain*%20OR%20russia)&mode=artlist&maxrecords=50&format=rss | FAIL 0 | 0 | URLError: <urlopen error _ssl.c:1063: The handshake operation timed out> | 15.1 |

## Соцсети (RSSHub/Telegram)

| id | url | status | items | ошибка | сек |
|---|---|---|---|---|---|
| tg-mod_russia | https://rsshub.app/telegram/channel/mod_russia | FAIL 403 | 0 | HTTP 403 | 0.1 |
| tg-rian_ru | https://rsshub.app/telegram/channel/rian_ru | FAIL 403 | 0 | HTTP 403 | 0.1 |
| tg-ukrinform | https://rsshub.app/telegram/channel/ukrinform | FAIL 403 | 0 | HTTP 403 | 0.1 |
| tg-skynews | https://rsshub.app/telegram/channel/skynews | FAIL 403 | 0 | HTTP 403 | 0.0 |
| tg-bbcrussian | https://rsshub.app/telegram/channel/bbcrussian | FAIL 403 | 0 | HTTP 403 | 0.0 |
| tg-dw_russian | https://rsshub.app/telegram/channel/dw_russian | FAIL 403 | 0 | HTTP 403 | 0.0 |
| tg-mod@mirror | https://rsshub.rssforever.com/telegram/channel/mod_russia | FAIL 0 | 0 | TimeoutError: The read operation timed out | 15.6 |
| tg-rian@mirror | https://rsshub.rssforever.com/telegram/channel/rian_ru | FAIL 0 | 0 | TimeoutError: The read operation timed out | 15.6 |

Итого: 21 OK, 19 FAIL

## Ридер-прокси и обход блокировок

| r.jina.ai (bbc) | OK 200 | символов: 12854 |  |
| allorigins (lenta.ru) | FAIL | символов: 0 | HTTPError: HTTP Error 522: <none> |
| codetabs (lenta.ru) | FAIL | символов: 0 | HTTPError: HTTP Error 521: <none> |
| corsproxy (lenta.ru) | FAIL | символов: 0 | HTTPError: HTTP Error 401: Unauthorized |
| wayback-api (lenta.ru) | OK 200 | символов: 202 |  |

