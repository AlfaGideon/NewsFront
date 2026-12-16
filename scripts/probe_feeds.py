#!/usr/bin/env python3
"""Диагностика RSS-лент: приоритетные URL из DefaultSources.kt + кандидаты."""
import re
import sys
import time
import json
import urllib.request
import urllib.error
import urllib.parse
from concurrent.futures import ThreadPoolExecutor

APP_KT = "app/src/main/java/com/newsfront/app/data/DefaultSources.kt"
UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")

CANDIDATES = [
    # волна 3: повтор с Accept-Language для источников с 403/502
    ("ru", "kommersant-rl", "https://www.kommersant.ru/rss/news.rss"),
    ("ru", "meduza-rl", "https://meduza.io/rss"),
    ("ua", "espreso-rl", "https://espreso.tv/rss"),
    ("world", "f24-ru-rl", "https://www.france24.com/ru/rss"),
    ("world", "ap-rl", "https://apnews.com/hub/ap-top-news.rss"),
    ("world", "currenttime-rl", "https://www.currenttime.tv/rss"),
    # волна 4: расширение RSS + соцсети через RSSHub (github.com/DIYgod/RSSHub)
    ("world", "guardian", "https://www.theguardian.com/world/rss"),
    ("world", "aljazeera", "https://www.aljazeera.com/xml/rss/all.xml"),
    ("world", "npr", "https://feeds.npr.org/1001/rss.xml"),
    ("world", "nyt-world", "https://rss.nytimes.com/services/xml/rss/nyt/World.xml"),
    ("world", "cbc", "https://www.cbc.ca/webfeed/rss/rss-topstories"),
    ("world", "gdelt-a", "https://api.gdeltproject.org/api/v2/rss/summary?query=ukrain%20OR%20russia%20war&format=rss"),
    ("world", "gdelt-b", "https://api.gdeltproject.org/api/v2/rss/summary?query=(ukrain*%20OR%20russia)&mode=artlist&maxrecords=50&format=rss"),
    ("social", "tg-mod_russia", "https://rsshub.app/telegram/channel/mod_russia"),
    ("social", "tg-rian_ru", "https://rsshub.app/telegram/channel/rian_ru"),
    ("social", "tg-ukrinform", "https://rsshub.app/telegram/channel/ukrinform"),
    ("social", "tg-skynews", "https://rsshub.app/telegram/channel/skynews"),
    ("social", "tg-bbcrussian", "https://rsshub.app/telegram/channel/bbcrussian"),
    ("social", "tg-dw_russian", "https://rsshub.app/telegram/channel/dw_russian"),
    ("social", "tg-mod@mirror", "https://rsshub.rssforever.com/telegram/channel/mod_russia"),
    ("social", "tg-rian@mirror", "https://rsshub.rssforever.com/telegram/channel/rian_ru"),
]


def extract_app_sources():
    text = open(APP_KT, encoding="utf-8").read()
    out = []
    for m in re.finditer(
        r'id\s*=\s*"([^"]+)".*?name\s*=\s*"([^"]+)".*?url\s*=\s*"([^"]+)"',
        text, re.S,
    ):
        out.append(("app", m.group(1), m.group(2), m.group(3)))
    return out


def probe(item):
    kind, sid, *rest = item
    url = rest[-1]
    name = rest[0] if len(rest) > 1 else sid
    t0 = time.time()
    status, ctype, items, is_feed, err, final = 0, "", 0, False, "", url
    try:
        req = urllib.request.Request(url, headers={
            "User-Agent": UA,
            "Accept": "application/rss+xml,application/xml,text/xml,*/*",
            "Accept-Language": "ru-RU,ru;q=0.9,en;q=0.8",
        })
        with urllib.request.urlopen(req, timeout=15) as r:
            status = r.status
            ctype = (r.headers.get("Content-Type") or "")[:40]
            final = r.url
            raw = r.read(700_000)
        text = raw.decode("utf-8", "ignore")
        head = text.lstrip()[:300].lower()
        is_feed = ("<rss" in head) or ("<feed" in head) or (
            "<?xml" in head and "rss" in text[:3000].lower()
        )
        items = (len(re.findall(r"<item[\s>]", text, re.I))
                 + len(re.findall(r"<entry[\s>]", text, re.I)))
        if not is_feed:
            err = "не RSS (HTML?)"
        elif items == 0:
            err = "нет элементов"
    except urllib.error.HTTPError as e:
        status, err = e.code, f"HTTP {e.code}"
    except Exception as e:
        err = f"{type(e).__name__}: {str(e)[:70]}"
    return {
        "kind": kind, "id": sid, "name": name, "url": url, "final": final,
        "status": status, "ctype": ctype, "items": items, "is_feed": is_feed,
        "err": err, "sec": round(time.time() - t0, 1),
    }


def main():
    jobs = []
    for kind, sid, name, url in extract_app_sources():
        jobs.append((kind, sid, name, url))
    for kind, sid, url in CANDIDATES:
        jobs.append((kind, sid, url))

    with ThreadPoolExecutor(max_workers=10) as ex:
        results = list(ex.map(probe, jobs))

    lines = ["# Отчёт по RSS-лентам", ""]
    for section, title in (("app", "Источники приложения"),
                           ("ru", "Кандидаты РФ"), ("ua", "Кандидаты UA"),
                           ("world", "Кандидаты мир"),
                           ("social", "Соцсети (RSSHub/Telegram)")):
        rows = [r for r in results if r["kind"] == section]
        if not rows:
            continue
        lines += [f"## {title}", "",
                  "| id | url | status | items | ошибка | сек |",
                  "|---|---|---|---|---|---|"]
        for r in rows:
            mark = "OK" if (r["is_feed"] and r["items"] > 0) else "FAIL"
            lines.append(
                f"| {r['id']} | {r['url']} | {mark} {r['status']} "
                f"| {r['items']} | {r['err']} | {r['sec']} |"
            )
        lines.append("")

    fails = [r for r in results if not (r["is_feed"] and r["items"] > 0)]
    lines.append(f"Итого: {len(results) - len(fails)} OK, {len(fails)} FAIL")
    lines.append("")

    # Стратегии чтения полного текста (гонка в ArticleLoader):
    # ридер-прокси, серверные зеркала (обход 403 по IP), архив Wayback.
    lines += ["## Ридер-прокси и обход блокировок", ""]

    def check_reader(label, url, min_len=500, must_contain=None):
        body = ""
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=25) as resp:
                status = f"OK {resp.status}"
                body = resp.read(300_000).decode("utf-8", "ignore")
            ok = len(body) >= min_len
            if ok and must_contain and must_contain not in body:
                ok = False
            err = "" if ok else f"пусто/коротко ({len(body)})"
        except Exception as e:
            status, err = "FAIL", f"{type(e).__name__}: {str(e)[:80]}"
        lines.append(f"| {label} | {status} | символов: {len(body)} | {err} |")

    check_reader("r.jina.ai (bbc)", "https://r.jina.ai/https://www.bbc.com/news")
    check_reader(
        "allorigins (lenta.ru)",
        "https://api.allorigins.win/raw?url=" + urllib.parse.quote("https://lenta.ru/", safe=""),
    )
    check_reader(
        "codetabs (lenta.ru)",
        "https://api.codetabs.com/v1/proxy/?quest=" + urllib.parse.quote("https://lenta.ru/", safe=""),
    )
    check_reader(
        "corsproxy (lenta.ru)",
        "https://corsproxy.io/?url=" + urllib.parse.quote("https://lenta.ru/", safe=""),
    )
    check_reader(
        "wayback-api (lenta.ru)",
        "https://archive.org/wayback/available?url=" + urllib.parse.quote("https://lenta.ru/", safe=""),
        min_len=50,
        must_contain="archived_snapshots",
    )
    lines.append("")

    md = "\n".join(lines) + "\n"
    with open("feed-status.md", "w", encoding="utf-8") as f:
        f.write(md)
    with open("feed-status.json", "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=1)
    print(md)


if __name__ == "__main__":
    main()
