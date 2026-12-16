#!/usr/bin/env python3
"""Диагностика RSS-лент: приоритетные URL из DefaultSources.kt + кандидаты."""
import re
import sys
import time
import json
import urllib.request
import urllib.error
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
                           ("world", "Кандидаты мир")):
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

    md = "\n".join(lines) + "\n"
    with open("feed-status.md", "w", encoding="utf-8") as f:
        f.write(md)
    with open("feed-status.json", "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=1)
    print(md)


if __name__ == "__main__":
    main()
