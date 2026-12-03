"""Check feeds of serveur/config/sources.yaml, or discover candidate feeds for a list of sites.

Usage (from serveur/):
  .venv/bin/python scripts/verifier_flux.py                 # check every feed, report dead ones
  .venv/bin/python scripts/verifier_flux.py --discover LISTE.md [OUT.json]   # find feeds of each site
Polite: 8 parallel requests max, 15 s timeout, generic User-Agent.
"""
from __future__ import annotations

import calendar
import json
import os
import re
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from html import unescape
from pathlib import Path
from urllib.parse import urljoin, urlparse

import feedparser
import requests
import yaml

ROOT = Path(__file__).resolve().parents[1]
# Same User-Agent as suzette.collect (some sites, e.g. The Guardian, reject browser-like ones); override with SUZETTE_UA.
UA = {"User-Agent": os.environ.get("SUZETTE_UA", "TheSuzetteTime/0.1 (lecteur RSS personnel)")}
TIMEOUT = 15
WORKERS = 8
COMMON = ["/feed", "/feed/", "/rss", "/rss.xml", "/feed.xml", "/atom.xml", "/index.xml", "/rss/", "/feeds/all.rss"]
ALT = re.compile(r"<link[^>]+rel=[\"']alternate[\"'][^>]*>", re.I)


def fetch(url: str) -> bytes | None:
    try:
        r = requests.get(url, timeout=TIMEOUT, headers=UA)
        return r.content if r.status_code == 200 else None
    except requests.RequestException:
        return None


def check_feed(url: str) -> dict:
    """Return status, entries count and age in days of the newest entry."""
    t0 = time.time()
    content = fetch(url)
    res = {"url": url, "ok": False, "entries": 0, "age_days": None, "title": "", "s": 0.0}
    if content is None:
        return res
    p = feedparser.parse(content)
    dates = []
    for e in p.entries:
        d = e.get("published_parsed") or e.get("updated_parsed")
        if d:
            dates.append(datetime.fromtimestamp(calendar.timegm(d), timezone.utc))
    res.update(entries=len(p.entries), title=p.feed.get("title", "")[:60], s=round(time.time() - t0, 1))
    if p.entries and dates:
        res["age_days"] = round((datetime.now(timezone.utc) - max(dates)).total_seconds() / 86400, 1)
        res["ok"] = True
    return res


def discover(site: str) -> list[str]:
    cands: list[str] = []
    html = fetch(site)
    if html:
        text = html.decode("utf-8", "ignore")
        for tag in ALT.findall(text):
            if re.search(r"rss|atom|xml", tag, re.I):
                m = re.search(r"href=[\"']([^\"']+)", tag)
                if m:
                    cands.append(urljoin(site, unescape(m.group(1))))
    root = f"{urlparse(site).scheme}://{urlparse(site).netloc}"
    base = site.rstrip("/")
    for path in COMMON:
        cands.append(base + path)
        if root != base:
            cands.append(root + path)
    seen, out = set(), []
    for c in cands:
        if c not in seen:
            seen.add(c)
            out.append(c)
    return out[:14]


def discover_site(site: str) -> dict:
    good = []
    for url in discover(site):
        r = check_feed(url)
        if r["ok"]:
            good.append(r)
    return {"site": site, "feeds": good}


def check_sources() -> int:
    data = yaml.safe_load((ROOT / "config/sources.yaml").read_text(encoding="utf-8"))
    jobs = [(t, f) for t, th in data["themes"].items() for f in th["feeds"]]
    with ThreadPoolExecutor(WORKERS) as ex:
        results = list(ex.map(lambda j: check_feed(j[1]["url"]), jobs))
    dead = 0
    for (theme, f), r in zip(jobs, results):
        limit = 90 if theme in ("sciences_nature", "art", "psychologie", "couture_crochet_broderie") else 30
        if not r["ok"] or r["age_days"] > limit:
            dead += 1
            print(f"MORT/ANCIEN  {theme:22} {f['name']:35} age={r['age_days']} {f['url']}")
    print(f"{len(jobs)} flux vérifiés, {dead} à corriger")
    return 1 if dead else 0


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "--discover":
        sites = re.findall(r"\]\((https?://[^)\s]+)\)", re.sub(r"\n\s+", " ", Path(sys.argv[2]).read_text(encoding="utf-8")))
        with ThreadPoolExecutor(WORKERS) as ex:
            res = list(ex.map(discover_site, sites))
        out = json.dumps(res, ensure_ascii=False, indent=1)
        if len(sys.argv) > 3:
            Path(sys.argv[3]).write_text(out, encoding="utf-8")
        for r in res:
            print(r["site"], "->", [(f["url"], f["age_days"]) for f in r["feeds"][:3]])
    else:
        sys.exit(check_sources())
