#!/usr/bin/env python3
"""Check every library website listed in Libraries.kt and write a static status page.

Usage: status.py <Libraries.kt> <output dir>
Writes <output dir>/index.html and <output dir>/status.json. Stdlib only.

The check mirrors the app's ServerStatus: GET the library's base URL, classify by
HTTP code and time. It runs from a GitHub runner (outside Taiwan), so a site that
blocks foreign traffic shows as down here even when it works for the app.
"""
import concurrent.futures
import html
import http.client
import json
import re
import ssl
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone

SLOW_S = 8.0
TIMEOUT_S = 20
UA = "Mozilla/5.0 (compatible; taiwan-libraries-search-status)"
LIB_RE = re.compile(
    r'(?:hylib|Library)\(\s*"([a-z0-9_]+)",\s*"([^"]+)",\s*"([^"]+)",\s*(?:Platform\.\w+,\s*)?"(https?://[^"]+)"'
)


def parse_libraries(path):
    src = open(path, encoding="utf-8").read()
    body = src[src.index("val ALL"):]
    libs = [dict(id=i, name=n, region=r, url=u) for i, n, r, u in LIB_RE.findall(body)]
    if len(libs) < 30:
        sys.exit(f"parsed only {len(libs)} libraries from {path}; the regex no longer matches")
    return libs


def fetch(url, tls12=False):
    ctx = ssl.create_default_context()
    if tls12:  # some servers (cis2.ntl.edu.tw) fail the TLS 1.3 handshake
        ctx.maximum_version = ssl.TLSVersion.TLSv1_2
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "text/html"})
    with urllib.request.urlopen(req, timeout=TIMEOUT_S, context=ctx) as r:
        r.read(2_000_000)
        return r.status


def attempt(url):
    """Returns (http code or None, error text or None)."""
    try:
        try:
            return fetch(url), None
        except urllib.error.URLError as e:
            if not isinstance(e.reason, ssl.SSLError):
                raise
            return fetch(url, tls12=True), None
    except urllib.error.HTTPError as e:
        return e.code, None
    except (urllib.error.URLError, TimeoutError, http.client.HTTPException, OSError) as e:
        reason = getattr(e, "reason", e)
        return None, type(reason).__name__


def check(lib):
    # like the app: a transient failure gets one more try before it counts
    for n in range(2):
        t0 = time.time()
        code, err = attempt(lib["url"])
        sec = time.time() - t0
        if code is not None and code < 500:
            break
        if n == 0:
            time.sleep(2)
    if code is None:
        level, text = "down", f"連不上（{err}）"
    elif code >= 500:
        level, text = "down", f"伺服器故障（HTTP {code}）"
    elif code >= 400:
        level, text = "warn", f"有回應但首頁被拒絕（HTTP {code}）"
    elif sec >= SLOW_S:
        level, text = "slow", "很慢"
    else:
        level, text = "ok", "正常"
    return {**lib, "level": level, "text": text, "seconds": round(sec, 1), "code": code}


LABEL = {"ok": "正常", "slow": "很慢", "warn": "被拒絕", "down": "連不上"}


def render(results, now_utc):
    tw = (now_utc + timedelta(hours=8)).strftime("%Y-%m-%d %H:%M")
    count = {k: sum(1 for r in results if r["level"] == k) for k in LABEL}
    rows = []
    for r in results:
        rows.append(
            f'<tr class="{r["level"]}"><td>{html.escape(r["name"])}</td><td>{html.escape(r["region"])}</td>'
            f'<td><span class="dot"></span>{LABEL[r["level"]]}</td>'
            f'<td>{html.escape(r["text"])}</td><td>{r["seconds"]:.1f}</td>'
            f'<td><a href="{html.escape(r["url"])}">{html.escape(r["id"])}</a></td></tr>'
        )
    summary = "、".join(f"{LABEL[k]} {v}" for k, v in count.items())
    return f"""<!doctype html>
<html lang="zh-Hant"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>圖書館網站狀態</title>
<style>
body{{font-family:system-ui,"Noto Sans TC",sans-serif;margin:1.5rem auto;max-width:56rem;padding:0 1rem;color:#222}}
table{{border-collapse:collapse;width:100%}}
th,td{{text-align:left;padding:.35rem .5rem;border-bottom:1px solid #ddd;font-size:.92rem}}
.dot{{display:inline-block;width:.7rem;height:.7rem;border-radius:50%;margin-right:.4rem;background:#999}}
.ok .dot{{background:#2ea043}} .slow .dot,.warn .dot{{background:#f57c00}} .down .dot{{background:#e53935}}
.note{{color:#666;font-size:.85rem}}
@media(prefers-color-scheme:dark){{body{{background:#161b22;color:#ddd}}th,td{{border-color:#333}}.note{{color:#999}}a{{color:#79b8ff}}}}
</style></head><body>
<h1>圖書館網站狀態</h1>
<p>更新時間 {tw}（台灣時間），每小時自動檢查一次。{summary}。</p>
<p class="note">檢查的是各館首頁，從 GitHub 的伺服器（美國）連線；失敗會再試一次。
海外連線被擋的網站在這裡會顯示連不上，實際在台灣用 App 不一定有問題。「很慢」是讀完首頁超過 {SLOW_S:.0f} 秒。
資料也有 <a href="status.json">JSON</a>。</p>
<table><thead><tr><th>圖書館</th><th>區域</th><th>狀態</th><th>說明</th><th>秒</th><th>網站</th></tr></thead>
<tbody>
{chr(10).join(rows)}
</tbody></table>
</body></html>
"""


def main():
    libs = parse_libraries(sys.argv[1])
    out = sys.argv[2]
    now = datetime.now(timezone.utc)
    with concurrent.futures.ThreadPoolExecutor(max_workers=10) as pool:
        results = list(pool.map(check, libs))
    import os
    os.makedirs(out, exist_ok=True)
    with open(os.path.join(out, "status.json"), "w", encoding="utf-8") as f:
        json.dump({"generated_at": now.isoformat(timespec="seconds"), "libraries": results}, f, ensure_ascii=False, indent=1)
    with open(os.path.join(out, "index.html"), "w", encoding="utf-8") as f:
        f.write(render(results, now))
    for k in LABEL:
        print(k, sum(1 for r in results if r["level"] == k))


if __name__ == "__main__":
    main()
