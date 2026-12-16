#!/usr/bin/env python3
"""Проверка провайдеров перевода (gtx, LibreTranslate-инстансы, MyMemory).

Проверяет 4 направления: en→ru, uk→ru, ru→uk, ru→en.
Результат — translation-status.md (+ JSON), публикуется в ветку reports.
"""
import json
import urllib.request
import urllib.parse
import urllib.error
from concurrent.futures import ThreadPoolExecutor

PAIRS = [
    ("en-ru", "The meeting ended without an agreement between the sides.", "en", "ru"),
    ("uk-ru", "Президент повідомив про нові обстріли вздовж лінії фронту.", "uk", "ru"),
    ("ru-uk", "Сторона обсудила условия прекращения огня на следующей неделе.", "ru", "uk"),
    ("ru-en", "Переговоры продолжились во вторник в закрытом формате.", "ru", "en"),
]

GOOGLE_ENDPOINTS = [
    ("gtx-gapis", "https://translate.googleapis.com/translate_a/single"),
    ("gtx-tgoogle", "https://translate.google.com/translate_a/single"),
]

LIBRE_ENDPOINTS = [
    ("lt-terraprint", "https://translate.terraprint.co"),
    ("lt-vern", "https://lt.vern.cc"),
    ("lt-fedilab", "https://translate.fedilab.app"),
    ("lt-pussthecat", "https://libretranslate.pussthecat.org"),
    ("lt-distantcat", "https://lt.distantcat.com"),
]

MYMEMORY = ("mymemory", "https://api.mymemory.translated.net/get")

ERROR_MARKERS = (
    "please select two distinct", "mymemory warning", "quota exceeded",
    "api key", "unauthorized", "invalid language pair", "rate limit",
    "you used all available",
)

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")


def plausible(out, src):
    if not out or not out.strip():
        return False
    low = out.lower()
    return not any(m in low for m in ERROR_MARKERS)


def via_google(endpoint, q, sl, tl):
    url = (endpoint + "?client=gtx&sl=" + sl + "&tl=" + tl + "&dt=t&q=" +
           urllib.parse.quote(q))
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=12) as r:
        data = json.loads(r.read().decode("utf-8", "ignore"))
    parts = []
    for piece in data[0]:
        if piece and piece[0]:
            parts.append(piece[0])
    return "".join(parts)


def via_libre(base, q, sl, tl):
    body = json.dumps({"q": q, "source": sl, "target": tl,
                       "format": "text"}).encode("utf-8")
    req = urllib.request.Request(
        base + "/translate", data=body, method="POST",
        headers={"User-Agent": UA, "Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=15) as r:
        data = json.loads(r.read().decode("utf-8", "ignore"))
    if "error" in data:
        raise RuntimeError(str(data["error"])[:80])
    return data.get("translatedText", "")


def via_mymemory(q, sl, tl):
    url = (MYMEMORY[1] + "?q=" + urllib.parse.quote(q) +
           "&langpair=" + sl + "|" + tl)
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=12) as r:
        data = json.loads(r.read().decode("utf-8", "ignore"))
    return (data.get("responseData") or {}).get("translatedText", "")


def test_provider(provider):
    name, kind, target = provider
    results = []
    for pid, q, sl, tl in PAIRS:
        try:
            if kind == "google":
                out = via_google(target, q, sl, tl)
            elif kind == "libre":
                out = via_libre(target, q, sl, tl)
            else:
                out = via_mymemory(q, sl, tl)
            ok = plausible(out, q) and out.strip() != q.strip()
            results.append({"pair": pid, "ok": ok,
                            "out": out.strip()[:70],
                            "err": "" if ok else "пусто/ошибка/совпадение"})
        except Exception as e:
            results.append({"pair": pid, "ok": False, "out": "",
                            "err": f"{type(e).__name__}: {str(e)[:70]}"})
    all_ok = all(r["ok"] for r in results)
    some_ok = any(r["ok"] for r in results)
    status = "OK" if all_ok else ("PARTIAL" if some_ok else "FAIL")
    return {"name": name, "kind": kind, "target": target,
            "status": status, "results": results}


def main():
    providers = (
        [("google", n, u) for n, u in GOOGLE_ENDPOINTS] +
        [("libre", n, u) for n, u in LIBRE_ENDPOINTS] +
        [("mymemory", MYMEMORY[0], MYMEMORY[1])]
    )
    with ThreadPoolExecutor(max_workers=8) as ex:
        report = list(ex.map(test_provider, providers))

    lines = ["# Отчёт по провайдерам перевода", "",
             "| провайдер | статус | en→ru | uk→ru | ru→uk | ru→en |",
             "|---|---|---|---|---|---|"]
    for r in report:
        cells = []
        for res in r["results"]:
            mark = "✓" if res["ok"] else "✗"
            if not res["ok"] and res["err"]:
                mark += " " + res["err"][:30]
            cells.append(mark)
        lines.append(f"| {r['name']} | {r['status']} | " + " | ".join(cells) + " |")
    lines.append("")
    lines.append("Детали:")
    for r in report:
        for res in r["results"]:
            if res["ok"]:
                lines.append(f"- {r['name']} [{res['pair']}] → {res['out']}")

    md = "\n".join(lines) + "\n"
    with open("translation-status.md", "w", encoding="utf-8") as f:
        f.write(md)
    with open("translation-status.json", "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)
    print(md)


if __name__ == "__main__":
    main()
