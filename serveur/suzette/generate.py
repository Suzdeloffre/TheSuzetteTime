"""Pipeline: python -m suzette.generate --date AAAA-MM-JJ"""
from __future__ import annotations

import argparse
import json
import os
import sys
import tempfile
import time as clock
from contextlib import contextmanager
from dataclasses import dataclass, field, replace
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from typing import Callable
from zoneinfo import ZoneInfo

import yaml

from . import fulltext
from . import horoscope as horo
from . import script as scr
from . import voice as vox
from .collect import Fetcher, collect, http_fetch
from . import memory as mem
from .balance import balance_stats, load_feedback
from .classify import apply_llm_labels, classify_articles
from .config import OUTPUT_DIR, Feed, Settings, load_settings, load_sources, with_feed_reliability
from .embed import CachedEmbedder, Embedder, default_embedder
from .filter import drop_already_broadcast, filter_sources, merge_duplicates
from .history import load_history, record_edition
from .llm import LLM, GeminiLLM, LLMError, NoLLM
from .models import Article
from .report import build_report, write_report
from .scoring import apply_llm_importance, score_articles
from .selection import select
from .storage import LocalStorage, Storage, load_profile, open_storage
from .weather import JsonFetcher, fetch_weather, http_json

PARIS = ZoneInfo("Europe/Paris")
FEEDBACK_FILE = "retours.json"  # 👍/👎 votes written by the API (F28)
RESERVE_FILE = "reserve.json"  # good articles left aside, offered again the next days (F30)


def archive_names(day: date, history: bytes | None = None) -> list[str]:
    """History archives that ``record_edition`` may extend today: this month's, the previous one's and those of
    every month still in ``historique.json`` (after a long pause, old entries go to older archives, which must be
    read first so that they are extended, never replaced)."""
    prev = (day.replace(day=1) - timedelta(days=1))
    months = {(d.year, d.month) for d in (prev, day)}
    try:
        for e in json.loads(history.decode("utf-8")).get("entries", []) if history else []:
            d = date.fromisoformat(e["date"])
            months.add((d.year, d.month))
    except (ValueError, KeyError, TypeError, AttributeError):
        pass
    return [f"archives/historique-{y:04d}-{m:02d}.json" for y, m in sorted(months)]


@dataclass
class Deps:
    """Everything that touches the outside world, replaceable in tests."""
    fetch: Fetcher = http_fetch
    page_fetch: Fetcher = http_fetch  # article pages (full text for the radio)
    page_delay_s: float = fulltext.PAGE_DELAY_S
    weather_fetch: JsonFetcher = http_json
    embedder: Embedder | None = None
    llm: LLM | None = None
    synthesizer: vox.Synthesizer | None = None
    synth_factory: Callable[[], vox.Synthesizer] | None = None
    now: Callable[[], datetime] = lambda: datetime.now(timezone.utc)


def shortlist(articles: list[Article], settings: Settings) -> list[Article]:
    """First automatic triage, never more than ``shortlist_size``: the best article of each theme first
    (as many themes as fit), then the best of the rest."""
    size = settings.shortlist_size
    ranked = sorted(articles, key=lambda a: (-a.score_raw, a.id))
    chosen: list[Article] = []
    themes: set[str] = set()
    for a in ranked:
        if a.theme not in themes and len(chosen) < size:
            themes.add(a.theme)
            chosen.append(a)
    for a in ranked:
        if len(chosen) >= size:
            break
        if a not in chosen:
            chosen.append(a)
    return sorted(chosen, key=lambda a: (-a.score_raw, a.id))


class Timer:
    """Duration of each pipeline stage, in seconds (``with timer.step("collecte"): ...``)."""

    def __init__(self) -> None:
        self.steps: dict[str, float] = {}

    @contextmanager
    def step(self, name: str):
        t0 = clock.monotonic()
        try:
            yield
        finally:
            self.steps[name] = round(self.steps.get(name, 0.0) + clock.monotonic() - t0, 2)


def _horoscope_facts(birth_path: Path | None, day: date, alerts: list[str]) -> dict | None:
    try:
        birth = horo.load_birth(birth_path)
        return horo.compute_facts(day, birth) if birth else None
    except Exception as exc:  # noqa: BLE001
        alerts.append(f"Horoscope indisponible ({type(exc).__name__}: {str(exc)[:80]})")
        return None


def _build_radio(texts: dict[str, str], folder: Path, deps: Deps, settings: Settings, alerts: list[str],
                 durations: dict[str, float] | None = None) -> list[dict]:
    synth = deps.synthesizer
    if synth is None:
        try:
            synth = deps.synth_factory() if deps.synth_factory else vox.PiperSynthesizer(settings.voice_model)
        except Exception as exc:  # noqa: BLE001
            alerts.append(f"Voix indisponible, rubriques sans audio ({type(exc).__name__}: {str(exc)[:80]})")
    ids = [(seg_id, title) for seg_id, title in scr.SEGMENTS if seg_id in texts]

    def render(seg_id: str) -> tuple[str, float | None, str | None, float]:
        t0 = clock.monotonic()
        audio_rel = f"audio/{seg_id}.ogg"
        try:
            duration = vox.render_segment(texts[seg_id], folder / audio_rel, synth)
            return audio_rel, duration, None, clock.monotonic() - t0
        except Exception as exc:  # noqa: BLE001
            return "", None, f"Synthèse en échec pour « {seg_id} » ({type(exc).__name__}: {str(exc)[:80]})", \
                clock.monotonic() - t0

    results: dict[str, tuple] = {}
    if synth is not None:
        # Measured: 3 sections in parallel gain under 5 % (Piper/onnxruntime already uses every core): sequential.
        results = {seg_id: render(seg_id) for seg_id, _ in ids}
    segments = []
    for seg_id, title in ids:
        text = texts[seg_id]
        audio_rel, duration, alert, seconds = results.get(seg_id, ("", None, None, 0.0))
        if alert:
            alerts.append(alert)
        if durations is not None and seg_id in results:
            durations[seg_id] = round(seconds, 2)
        if duration is None:
            duration = vox.estimate_duration(text)
        segments.append({"id": seg_id, "title": title, "audio": audio_rel, "duration_s": round(duration, 1),
                         "subtitles": vox.subtitles(text, duration)})
    return segments


def _apply_summaries(selected: list[Article], cross_texts: dict[str, list[dict]], resumes) -> None:
    """Front-page summary of the paywalled articles that got free texts from other sources.

    Without such a text (excerpt only) there is no summary. The <en> tags never reach the edition.
    """
    if not isinstance(resumes, dict):
        return
    for a in selected:
        text = resumes.get(a.id)
        sources = [t["source"] for t in cross_texts.get(a.id, [])]
        if a.paywall and sources and isinstance(text, str) and vox.strip_tags(text).strip():
            a.summary = {"text": " ".join(vox.strip_tags(text).split()), "sources": sources}


def _edition(day: date, fallback: bool, articles: list[Article], weather, horoscope, segments, alerts) -> dict:
    return {
        "schema_version": 1, "date": day.isoformat(),
        "generated_at": datetime.now(PARIS).isoformat(timespec="seconds"), "fallback": fallback,
        "articles": [a.to_contract() for a in articles], "weather": weather, "horoscope": horoscope,
        "radio": {"segments": segments}, "report": {"json": "rapport.json", "markdown": "rapport.md"},
        "alerts": list(alerts),
    }


def run(day: date, settings: Settings, deps: Deps, feeds: list[Feed], theme_weights: dict[str, float],
        out_root: Path = OUTPUT_DIR, birth_path: Path | None = None) -> dict:
    started = clock.monotonic()
    folder = out_root / day.isoformat()
    folder.mkdir(parents=True, exist_ok=True)
    alerts: list[str] = []
    llm = deps.llm or NoLLM()
    funnel: dict = {}
    script_stats: dict = {}
    selected: list[Article] = []
    rejected: list[tuple[Article, str]] = []
    timer = Timer()
    synth_durations: dict[str, float] = {}
    report_extra: dict = {}  # shortlist and weekly balance (F39), filled once the selection is done
    try:
        now = deps.now()
        with timer.step("collecte"):
            articles, feed_alerts, stats = collect(feeds, settings, now, deps.fetch)
        alerts += feed_alerts
        funnel.update(feeds=stats["feeds"], feeds_ok=stats["feeds_ok"], collected=len(articles))
        history = load_history(out_root / "historique.json")
        with timer.step("filtre_doublons"):
            articles, counts = filter_sources(articles, settings)
            funnel.update(counts)
            funnel["after_source_filter"] = len(articles)
            reserve = mem.load_reserve(out_root / RESERVE_FILE, day, settings, articles, history)
            articles += reserve
            funnel["from_reserve"] = len(reserve)
            embedder = deps.embedder
            if embedder is None:
                embedder, alert = default_embedder(settings.embedding_model)
                if alert:
                    alerts.append(alert)
                else:
                    embedder = CachedEmbedder(embedder, out_root / "embeddings.npz", settings.embedding_model)
            articles, removed = merge_duplicates(articles, settings, embedder)
            funnel["duplicates"] = len(removed)
            funnel["after_duplicates"] = len(articles)
        with timer.step("classement"):
            funnel["classification"] = classify_articles(articles, settings, embedder, theme_weights)
        with timer.step("filtre_doublons"):
            articles, rebroadcast = drop_already_broadcast(articles, history, day, settings, embedder)
            funnel.update(rebroadcast)
            if hasattr(embedder, "save"):
                embedder.save()
                funnel["embeddings_cached"], funnel["embeddings_computed"] = embedder.hits, embedder.misses
        funnel["scored"] = len(articles)
        feedback = load_feedback(out_root / FEEDBACK_FILE)
        funnel["feedback_votes"] = len(feedback)
        with timer.step("embeddings_score"):
            score_articles(articles, theme_weights, history, settings, embedder, now, day, feedback)
            candidates = shortlist(articles, settings)
        funnel["shortlisted"] = len(candidates)
        with timer.step("tri_ia"):
            if llm.available and candidates:
                try:
                    allowed = sorted(theme_weights)
                    answer = llm.ask_json(scr.triage_prompt(candidates, allowed), step="tri",
                                          thinking=settings.thinking_triage)
                    notes = answer.get("notes", {})
                    funnel["ai_relabelled"] = apply_llm_labels(candidates, answer, allowed)
                    apply_llm_importance(candidates, {k: float(v) for k, v in notes.items()
                                                      if isinstance(v, (int, float))}, settings)
                except (LLMError, ValueError, AttributeError) as exc:
                    alerts.append(f"Tri final par l'IA indisponible : {exc}")
            elif not llm.available:
                alerts.append("IA non utilisée pour le tri (pas de clé ou quota) : importance par couverture seulement")
        with timer.step("selection"):
            funnel["follow_ups"] = mem.link_follow_ups(candidates, history, day, settings, embedder)
            selected, rejected = select(candidates, settings, embedder, history, day, feedback)
            mem.save_reserve(out_root / RESERVE_FILE, [a for a, _ in rejected], day, settings)
        funnel["kept"] = len(selected)
        report_extra["candidates"] = candidates
        report_extra["balance_stats"] = balance_stats(settings, history, selected, day, feedback)

        weather = None
        with timer.step("meteo"):
            try:
                weather = fetch_weather(day, settings, deps.weather_fetch)
            except Exception as exc:  # noqa: BLE001
                alerts.append(f"Météo indisponible ({type(exc).__name__}: {str(exc)[:80]})")
            facts = _horoscope_facts(birth_path, day, alerts)

        full_texts: dict[str, str] = {}
        cross_texts: dict[str, list[dict]] = {}
        with timer.step("textes_complets"):
            if llm.available:  # the full text only feeds the AI script
                full_texts, text_alerts = fulltext.fetch_full_texts(selected, settings, deps.page_fetch,
                                                                    delay_s=deps.page_delay_s)
                alerts += text_alerts
                cross_texts, cross_alerts = fulltext.fetch_cross_texts(
                    selected, settings, deps.page_fetch, delay_s=deps.page_delay_s, delay_first=bool(full_texts))
                alerts += cross_alerts
        script_stats["fulltext_articles"] = len(full_texts)
        script_stats["fulltext_chars"] = sum(len(t) for t in full_texts.values())
        script_stats["cross_texts"] = sum(len(v) for v in cross_texts.values())
        script_stats["cross_chars"] = sum(len(t["texte"]) for v in cross_texts.values() for t in v)

        texts = scr.template_script(day, selected, weather, facts is not None,
                                    horo.template_texts(facts) if facts else None)
        horo_texts = None
        with timer.step("script_ia"):
            if llm.available:
                try:
                    answer = llm.ask_json(scr.script_prompt(day, selected, weather, facts, full_texts, cross_texts),
                                          step="script", thinking=settings.thinking_script)
                    ai_script = answer.get("script", {})
                    texts.update({k: v for k, v in ai_script.items()
                                  if k in texts and isinstance(v, str) and v.strip()})
                    ht = answer.get("horoscope")
                    if facts and isinstance(ht, dict) and isinstance(ht.get("western"), str) \
                            and isinstance(ht.get("chinese"), str):
                        # Shown as text in the edition: language tags must never leak there.
                        horo_texts = {"western": vox.strip_tags(ht["western"]).strip(),
                                      "chinese": vox.strip_tags(ht["chinese"]).strip()}
                    _apply_summaries(selected, cross_texts, answer.get("resumes"))
                except (LLMError, ValueError, AttributeError) as exc:
                    alerts.append(f"Script IA indisponible, script modèle utilisé : {exc}")
            else:
                alerts.append("Script radio sans IA (script modèle)")
        if horo_texts:
            # The radio reads the AI horoscope too, not the computed template.
            texts["horoscope"] = f"{horo_texts['western']} {horo_texts['chinese']} {horo.DISCLAIMER}."
        words = scr.word_count(texts)
        script_stats.update(script_words=words, script_minutes=round(scr.estimated_minutes(words), 1))
        horoscope = horo.build_section(facts, horo_texts)
        with timer.step("synthese"):
            segments = _build_radio(texts, folder, deps, settings, alerts, synth_durations)
        edition = _edition(day, False, selected, weather, horoscope, segments, alerts)
        record_edition(out_root / "historique.json", day, selected, keep_days=mem.keep_days(settings))
    except Exception as exc:  # noqa: BLE001 - fallback edition (F5)
        alerts.append(f"Échec de la génération, édition de secours : {type(exc).__name__}: {str(exc)[:120]}")
        edition = _edition(day, True, selected, None, None, [], alerts)
    durations = {**timer.steps}
    if synth_durations:
        durations["synthese_par_rubrique"] = synth_durations
    usage = list(getattr(llm, "usage", []) or [])
    report = build_report(day, settings, funnel, selected, rejected, alerts, getattr(llm, "calls", 0),
                          clock.monotonic() - started,
                          extra={**script_stats, "durations_s": durations, "ai_usage": usage},
                          candidates=report_extra.get("candidates"), balance_stats=report_extra.get("balance_stats"))
    write_report(folder, report)
    if "script_words" in script_stats:  # report.py renders the markdown without these two lines
        with (folder / "rapport.md").open("a", encoding="utf-8") as md:
            md.write(f"\n## Script\n\n- Mots : {script_stats['script_words']}\n"
                     f"- Durée estimée : {script_stats['script_minutes']} min\n"
                     f"- Textes complets utilisés : {script_stats['fulltext_articles']} article(s), "
                     f"{script_stats['fulltext_chars']} caractères\n"
                     f"- Textes croisés (articles gratuits du même sujet) : {script_stats['cross_texts']} texte(s), "
                     f"{script_stats['cross_chars']} caractères\n")
    (folder / "edition.json").write_text(json.dumps(edition, ensure_ascii=False, indent=1), encoding="utf-8")
    return edition


def apply_profile(profile: dict | None, settings: Settings, workdir: Path) -> tuple[Settings, Path | None]:
    """Profile saved by the API first, then ``config/naissance.yaml`` (birth_path None = default file).

    A missing key keeps the file/default value; ``"naissance": null`` means no horoscope.
    """
    if not profile:
        return settings, None
    birth_path: Path | None = None
    if "naissance" in profile:
        b = profile["naissance"]
        birth_path = workdir / "naissance-absente.yaml"  # never created: load_birth returns None
        if isinstance(b, dict):
            birth_path = workdir / "naissance-profil.yaml"
            birth_path.write_text(yaml.safe_dump({
                "date": str(b["date"]), "time": str(b.get("heure", "12:00")), "place": b.get("lieu", ""),
                "latitude": b["latitude"], "longitude": b["longitude"],
                "timezone": b.get("fuseau", "Europe/Paris")}, allow_unicode=True), encoding="utf-8")
    changes: dict = {}
    m = profile.get("meteo")
    if isinstance(m, dict):
        changes["weather"] = {"place": m["lieu"], "latitude": m["latitude"], "longitude": m["longitude"],
                              "timezone": settings.weather.get("timezone", "Europe/Paris")}
    if isinstance(profile.get("nombre_articles"), int):
        changes["max_articles"] = profile["nombre_articles"]
    return replace(settings, **changes), birth_path


def run_stored(day: date, storage: Storage, settings: Settings, deps: Deps, feeds: list[Feed],
               theme_weights: dict[str, float]) -> dict:
    """Generate in a temporary folder, using the stored profile and history, then copy into the storage."""
    with tempfile.TemporaryDirectory(prefix="suzette-") as tmp:
        work = Path(tmp)
        history = storage.read("historique.json")
        if history is not None:
            (work / "historique.json").write_bytes(history)
        for name in ["embeddings.npz", RESERVE_FILE, FEEDBACK_FILE, *archive_names(day, history)]:
            data = storage.read(name)
            if data is not None:
                (work / name).parent.mkdir(parents=True, exist_ok=True)
                (work / name).write_bytes(data)
        settings, birth_path = apply_profile(load_profile(storage), settings, work)
        edition = run(day, settings, deps, feeds, theme_weights, work, birth_path)
        # The votes are only read here: the API may record a new one during the generation.
        for f in sorted(p for p in work.rglob("*") if p.is_file() and p.suffix != ".yaml" and p.name != FEEDBACK_FILE):
            storage.write(f.relative_to(work).as_posix(), f.read_bytes())
    return edition


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Génère l'édition quotidienne The Suzette Time")
    parser.add_argument("--date", required=True, help="AAAA-MM-JJ ou « today » (date de Paris)")
    parser.add_argument("--out", type=Path, default=None,
                        help="dossier local (sinon SUZETTE_STOCKAGE : dossier ou gs://compartiment)")
    args = parser.parse_args(argv)
    day = datetime.now(PARIS).date() if args.date == "today" else date.fromisoformat(args.date)
    settings = load_settings()
    feeds, theme_weights = load_sources()
    settings = with_feed_reliability(settings, feeds)
    llm = GeminiLLM(settings.gemini_model, settings.max_llm_calls, fallback_model=settings.gemini_fallback_model) if os.environ.get("GEMINI_API_KEY") else NoLLM()
    storage = LocalStorage(args.out) if args.out else open_storage()
    t0 = clock.monotonic()
    edition = run_stored(day, storage, settings, Deps(llm=llm), feeds, theme_weights)
    print(f"Édition {edition['date']} écrite dans le stockage en {clock.monotonic() - t0:.0f} s "
          f"({len(edition['articles'])} articles, secours : {edition['fallback']}, alertes : {len(edition['alerts'])})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
