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

from . import context as ctx
from . import fulltext
from . import horoscope as horo
from . import script as scr
from . import voice as vox
from . import weekly
from .collect import Fetcher, collect, http_fetch
from . import memory as mem
from . import years
from .entities import shared_names
from .memory import memory_settings
from .balance import balance_stats, load_feedback
from .classify import apply_llm_labels, classify_articles
from .config import OUTPUT_DIR, Feed, Settings, load_settings, load_sources, with_feed_reliability
from .embed import CachedEmbedder, Embedder, default_embedder
from .filter import drop_already_broadcast, filter_content, filter_sources, merge_duplicates
from .history import load_history, record_edition
from .llm import LLM, GeminiLLM, LLMError, NemotronLLM, NoLLM
from .models import Article
from .report import build_report, write_report
from .scoring import apply_llm_importance, score_articles
from .selection import select
from .storage import LocalStorage, Storage, load_profile, open_storage
from .weather import JsonFetcher, fetch_weather, http_json

PARIS = ZoneInfo("Europe/Paris")
FEEDBACK_FILE = "retours.json"  # 👍/👎 votes written by the API (F28)
DOSSIERS_FILE = "dossiers.json"  # notes of the three dossiers, in the day folder (9:30 update)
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
    context_fetch: Fetcher = ctx.http_get  # French Wikipedia summaries (dossiers)
    context_delay_s: float = ctx.DELAY_S
    weather_fetch: JsonFetcher = http_json
    embedder: Embedder | None = None
    llm: LLM | None = None
    synthesizer: vox.Synthesizer | None = None
    synth_factory: Callable[[], vox.Synthesizer] | None = None
    now: Callable[[], datetime] = lambda: datetime.now(timezone.utc)


MIN_AI_IMPORTANCE = 0.2  # below this AI note, the article is not news (ex. a TV programme listing in a feed)


def split_worthless(candidates: list[Article]) -> tuple[list[Article], list[tuple[Article, str]]]:
    """Candidates the AI judged worthless never reach the selection, whatever the weekly balance wants.
    (Real case, 9 December 2026: « Bonjour chez vous ! — BONJOUR CHEZ VOUS 26/12/17 », note 0.1, was kept.)"""
    keep, out = [], []
    for a in candidates:
        if a.llm_importance is not None and a.llm_importance < MIN_AI_IMPORTANCE:
            out.append((a, f"jugé sans intérêt par l'IA (note {a.llm_importance:.1f})"))
        else:
            keep.append(a)
    return keep, out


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


def _load_birth(birth_path: Path | None, alerts: list[str]) -> horo.Birth | None:
    try:
        return horo.load_birth(birth_path)
    except Exception as exc:  # noqa: BLE001
        alerts.append(f"Horoscope indisponible ({type(exc).__name__}: {str(exc)[:80]})")
        return None


def _build_radio(texts: dict[str, str], folder: Path, deps: Deps, settings: Settings, alerts: list[str],
                 durations: dict[str, float] | None = None,
                 order: list[tuple[str, str]] | None = None) -> list[dict]:
    synth = deps.synthesizer
    if synth is None:
        try:
            synth = deps.synth_factory() if deps.synth_factory else vox.PiperSynthesizer(settings.voice_model)
        except Exception as exc:  # noqa: BLE001
            alerts.append(f"Voix indisponible, rubriques sans audio ({type(exc).__name__}: {str(exc)[:80]})")
    ids = [(seg_id, title) for seg_id, title in (order or scr.JOURNAL_SEGMENTS) if seg_id in texts]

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


def _edition(day: date, fallback: bool, articles: list[Article], weather, segments, alerts,
             revision: int = 1, updated_at: str | None = None, generated_at: str | None = None) -> dict:
    """Edition of the contract, schema_version 3 (no ``wake``; ``horoscope`` is always null: see F46, F47)."""
    edition = {
        "schema_version": 3, "revision": revision, "date": day.isoformat(),
        "generated_at": generated_at or datetime.now(PARIS).isoformat(timespec="seconds"), "fallback": fallback,
        "articles": [a.to_contract() for a in articles], "weather": weather, "horoscope": None,
        "radio": {"segments": segments}, "report": {"json": "rapport.json", "markdown": "rapport.md"},
        "alerts": list(alerts),
    }
    if updated_at:
        edition["updated_at"] = updated_at
    return edition


def _sources_of(a: Article, cross_texts: dict[str, list[dict]], encyclopedia: bool = False) -> list[str]:
    names = [a.source, *[t["source"] for t in cross_texts.get(a.id, [])]]
    if encyclopedia:
        names.append("Wikipédia")
    return list(dict.fromkeys(names))


def _set_long(a: Article, long_version: dict | None, cross_texts: dict[str, list[dict]],
              encyclopedia: bool = False) -> bool:
    """Store the written long version; a paywalled article with free sources also gets the short ``summary``."""
    if not long_version:
        return False
    a.long_summary = {"paragraphs": list(long_version["paragraphs"]),
                      "sources": _sources_of(a, cross_texts, encyclopedia)}
    if long_version.get("author"):
        a.long_summary["author"] = long_version["author"]
    free = [t["source"] for t in cross_texts.get(a.id, [])]
    if a.paywall and free:
        a.summary = {"text": long_version["paragraphs"][0], "sources": free}
    return True


def _ask(llm, alerts: list[str], prompt: str, step: str, thinking: str | None, tier: str, label: str) -> dict | None:
    """One AI call; any failure is a non-blocking alert and returns None. Backup events become alerts too."""
    try:
        return llm.ask_json(prompt, step=step, thinking=thinking, tier=tier)
    except (LLMError, ValueError, AttributeError) as exc:
        alerts.append(f"{label} : {exc}")
        return None
    finally:
        notes = getattr(llm, "notes", None)
        if isinstance(notes, list):
            alerts.extend(notes)
            notes.clear()


def _build_content(day: date, selected: list[Article], settings: Settings, deps: Deps, llm, alerts: list[str],
                   stats: dict, timer: Timer, dossier_ids: list[str], summary_ids: list[str],
                   dossiers: dict[str, dict], extra_cross: dict[str, list[dict]] | None = None) -> dict[str, list[dict]]:
    """Texts, context and Gemini calls for the dossiers (Flash, one call each) and the long versions of the other
    articles (one Flash-Lite call). ``dossiers`` is updated in place ({id: {"analyse", "notes_radio", "long"}}).
    Returns the cross texts. Without AI nothing is written (the template journal is used)."""
    want = [a for a in selected if a.id in set(dossier_ids) | set(summary_ids)]
    full_texts: dict[str, str] = {}
    cross_texts: dict[str, list[dict]] = {}
    authors: dict[str, str] = {}
    if not llm.available and want:
        alerts.append("Dossiers et versions longues sans IA (extraits seulement)")
    if not (llm.available and want):  # the texts only feed the AI
        return cross_texts
    with timer.step("textes_complets"):
        full_texts, text_alerts = fulltext.fetch_full_texts(want, settings, deps.page_fetch, delay_s=deps.page_delay_s,
                                                            authors=authors)
        alerts += text_alerts
        cross_texts, cross_alerts = fulltext.fetch_cross_texts(
            want, settings, deps.page_fetch, delay_s=deps.page_delay_s, delay_first=bool(full_texts),
            free_ids=frozenset(dossier_ids), max_pages=fulltext.MAX_CROSS_PAGES + 2 * len(dossier_ids))
        alerts += cross_alerts
    for aid, extra in (extra_cross or {}).items():
        cross_texts.setdefault(aid, []).extend(extra)
    stats["fulltext_articles"] = stats.get("fulltext_articles", 0) + len(full_texts)
    stats["fulltext_chars"] = stats.get("fulltext_chars", 0) + sum(len(t) for t in full_texts.values())
    stats["cross_texts"] = stats.get("cross_texts", 0) + sum(len(v) for v in cross_texts.values())
    stats["cross_chars"] = stats.get("cross_chars", 0) + sum(len(t["texte"]) for v in cross_texts.values() for t in v)
    rank_of = {a.id: n for n, a in enumerate(selected, 1)}
    needs_long = list(summary_ids)
    for aid in dossier_ids:
        a = next(x for x in selected if x.id == aid)
        with timer.step("contexte"):
            context, ctx_alerts = ctx.fetch_context(a, authors.get(a.id, ""), deps.context_fetch,
                                                    delay_s=deps.context_delay_s)
            alerts += ctx_alerts
            stats["context_items"] = stats.get("context_items", 0) + len(context)
        parsed = None
        if llm.available:
            with timer.step("dossiers_ia"):
                prompt = scr.dossier_prompt(day, a, rank_of[a.id], full_texts.get(a.id), cross_texts.get(a.id),
                                            context, authors.get(a.id, ""), portrait=settings.reader_portrait)
                answer = _ask(llm, alerts, prompt, f"dossier_{rank_of[a.id]}", settings.thinking_dossier, "flash",
                              f"Dossier IA indisponible pour « {a.title[:40]} », texte modèle utilisé")
            parsed = scr.parse_dossier_answer(answer) if answer is not None else None
            if answer is not None and parsed is None:
                alerts.append(f"Dossier vide dans la réponse de l'IA pour « {a.title[:40]} », texte modèle utilisé")
        if parsed:
            dossiers[a.id] = parsed
            if not _set_long(a, parsed["long"], cross_texts, bool(context)):
                needs_long.append(a.id)
        else:
            needs_long.append(a.id)
    todo = [a for a in selected if a.id in needs_long]
    if todo and llm.available:
        with timer.step("resumes_ia"):
            answer = _ask(llm, alerts, scr.summaries_prompt(day, todo, full_texts, cross_texts,
                                                         portrait=settings.reader_portrait), "resumes",
                          settings.thinking_summaries, "lite", "Versions longues indisponibles")
        resumes = answer.get("resumes") if isinstance(answer, dict) else None
        for a in todo:
            long_version = scr.parse_long_version(resumes.get(a.id)) if isinstance(resumes, dict) else None
            if not _set_long(a, long_version, cross_texts):
                alerts.append(f"Pas de version longue pour « {a.title[:40]} »")
    return cross_texts


def _build_journal(day: date, selected: list[Article], dossiers: dict[str, dict], settings: Settings, llm,
                   alerts: list[str], timer: Timer) -> dict[str, str]:
    """Texts of the journal: the AI's, the template for anything missing (an alert for a missing dossier)."""
    template = scr.template_journal(day, selected, dossiers)
    texts = template
    with timer.step("script_ia"):
        if llm.available:
            brief = {a.id: (a.long_summary or {}).get("paragraphs", []) for a in selected[scr.DOSSIERS:]}
            answer = _ask(llm, alerts, scr.journal_prompt(day, selected, dossiers, brief, portrait=settings.reader_portrait), "journal",
                          settings.thinking_script, "flash", "Journal IA indisponible, script modèle utilisé")
            if answer is not None:
                # The answer may nest the texts under "script" (older habit): both shapes are read.
                ai = answer.get("script") if isinstance(answer.get("script"), dict) else answer
                texts, missing = scr.check_journal(ai, selected, template)
                alerts += missing
        else:
            alerts.append("Journal sans IA (script modèle)")
    sources = " ".join([f"{a.title} {a.excerpt} {' '.join((a.long_summary or {}).get('paragraphs', []))}"
                        for a in selected] + [str(d.get("notes_radio", "")) + " " + str(d.get("analyse", ""))
                                              for d in dossiers.values()])
    texts = {key: years.fix_years(value, day, sources) for key, value in texts.items()}
    texts, cut = scr.fit_duration(texts)
    if cut:
        alerts.append(f"Journal raccourci pour tenir en {scr.MAX_MINUTES:.0f} minutes")
    return texts


def _build_weekly(week_start: date, birth_path: Path | None, settings: Settings, llm, alerts: list[str],
                  timer: Timer) -> tuple[dict, str] | None:
    """Weekly horoscope (F47): the document (audio not yet known) and the text read on the radio.

    One AI call (Flash); model text when it fails. None without birth data."""
    birth = _load_birth(birth_path, alerts)
    if birth is None:
        return None
    try:
        facts = weekly.week_facts(week_start, birth)
    except Exception as exc:  # noqa: BLE001
        alerts.append(f"Horoscope de la semaine indisponible ({type(exc).__name__}: {str(exc)[:80]})")
        return None
    content = None
    with timer.step("horoscope_ia"):
        if llm.available:
            answer = _ask(llm, alerts, weekly.prompt(week_start, facts), "horoscope", settings.thinking_horoscope,
                          "flash", "Horoscope de la semaine IA indisponible, texte modèle utilisé")
            content = weekly.parse_answer(answer, week_start) if answer is not None else None
            if answer is not None and content is None:
                alerts.append("Horoscope de la semaine : réponse de l'IA inutilisable, texte modèle utilisé")
        else:
            alerts.append("Horoscope de la semaine sans IA (texte modèle)")
    ai = content is not None
    content = content or weekly.template_content(week_start, facts)
    doc = weekly.build_document(week_start, content, ai, datetime.now(PARIS).isoformat(timespec="seconds"))
    spoken = weekly.spoken_text(content, doc["disclaimer"].rstrip("."))
    return doc, years.fix_years(spoken, week_start)


def _prepare(day: date, settings: Settings, deps: Deps, feeds: list[Feed], theme_weights: dict[str, float],
             out_root: Path, llm, timer: Timer, alerts: list[str], funnel: dict,
             exclude_urls: frozenset[str] = frozenset(), use_reserve: bool = True):
    """Collection, filters, classification, scoring, short list and triage (one Flash-Lite call).

    ``exclude_urls`` (9:30 update): articles already in today's edition are left out of the short list, and the
    reserve (articles rejected earlier) is not offered again (``use_reserve=False``).
    Returns (candidates, history, embedder, feedback)."""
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
        reserve = mem.load_reserve(out_root / RESERVE_FILE, day, settings, articles, history) if use_reserve else []
        articles += reserve
        funnel["from_reserve"] = len(reserve)
        articles, dropped = filter_content(articles, settings)  # roundups and fiction, also in the reserve
        funnel.update(dropped)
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
        candidates = shortlist([a for a in articles if a.url not in exclude_urls], settings)
    funnel["shortlisted"] = len(candidates)
    with timer.step("tri_ia"):
        if llm.available and candidates:
            allowed = sorted(theme_weights)
            answer = _ask(llm, alerts, scr.triage_prompt(candidates, allowed, settings.low_interest_topics,
                                                       portrait=settings.reader_portrait,
                                                       deep=settings.deep_preferences), "tri", settings.thinking_triage,
                          "lite", "Tri final par l'IA indisponible")
            if answer is not None:
                try:
                    notes = answer.get("notes", {})
                    funnel["ai_relabelled"] = apply_llm_labels(candidates, answer, allowed)
                    apply_llm_importance(candidates, {k: float(v) for k, v in notes.items()
                                                      if isinstance(v, (int, float))}, settings)
                except (ValueError, AttributeError) as exc:
                    alerts.append(f"Tri final par l'IA indisponible : {exc}")
        elif not llm.available:
            alerts.append("IA non utilisée pour le tri (pas de clé ou quota) : importance par couverture seulement")
    return candidates, history, embedder, feedback


def _ai_calls_summary(llm) -> dict:
    """Calls per model and per step, from the usage the LLM recorded (report, F32 budget)."""
    by_model: dict[str, int] = {}
    by_step: dict[str, dict[str, int]] = {}
    for u in list(getattr(llm, "usage", []) or []):
        by_model[u["model"]] = by_model.get(u["model"], 0) + 1
        step = by_step.setdefault(u["step"] or "?", {})
        step[u["model"]] = step.get(u["model"], 0) + 1
    return {"total": getattr(llm, "calls", 0), "flash": getattr(llm, "flash_calls", 0), "par_modele": by_model,
            "par_etape": by_step}


def _finish_report(folder: Path, day: date, settings: Settings, funnel: dict, selected, rejected, alerts, llm,
                   started: float, script_stats: dict, timer: Timer, synth_durations: dict, report_extra: dict,
                   name: str = "rapport") -> None:
    durations = {**timer.steps}
    if synth_durations:
        durations["synthese_par_rubrique"] = synth_durations
    usage = list(getattr(llm, "usage", []) or [])
    calls = _ai_calls_summary(llm)
    report = build_report(day, settings, funnel, selected, rejected, alerts, getattr(llm, "calls", 0),
                          clock.monotonic() - started,
                          extra={**script_stats, "durations_s": durations, "ai_usage": usage, "ai_calls": calls},
                          candidates=report_extra.get("candidates"), balance_stats=report_extra.get("balance_stats"))
    if name == "rapport":
        write_report(folder, report)
    else:  # 9:30 update: the night's report stays, the update's is written next to it
        with tempfile.TemporaryDirectory(prefix="suzette-rapport-") as tmp:
            write_report(Path(tmp), report)
            for ext in ("json", "md"):
                (folder / f"{name}.{ext}").write_bytes((Path(tmp) / f"rapport.{ext}").read_bytes())
    md = folder / f"{name}.md"
    lines = []
    if "script_words" in script_stats:  # report.py renders the markdown without these lines
        lines.append(f"\n## Journal\n\n- Mots : {script_stats['script_words']}\n"
                     f"- Durée estimée : {script_stats['script_minutes']} min\n"
                     f"- Textes complets utilisés : {script_stats.get('fulltext_articles', 0)} article(s), "
                     f"{script_stats.get('fulltext_chars', 0)} caractères\n"
                     f"- Textes croisés (articles gratuits du même sujet) : {script_stats.get('cross_texts', 0)} "
                     f"texte(s), {script_stats.get('cross_chars', 0)} caractères\n"
                     f"- Contexte encyclopédique : {script_stats.get('context_items', 0)} résumé(s)\n")
    lines.append(f"\n## Appels IA\n\n- Total : {calls['total']} (dont {calls['flash']} sur Gemini Flash)\n"
                 + "".join(f"- {step} : " + ", ".join(f"{m} ×{n}" for m, n in models.items()) + "\n"
                          for step, models in calls["par_etape"].items()))
    with md.open("a", encoding="utf-8") as f:
        f.write("".join(lines))


def run(day: date, settings: Settings, deps: Deps, feeds: list[Feed], theme_weights: dict[str, float],
        out_root: Path = OUTPUT_DIR, birth_path: Path | None = None) -> dict:
    """Night edition (revision 1): six articles in long version, three dossiers, journal of about 10 min."""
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
        candidates, history, embedder, feedback = _prepare(day, settings, deps, feeds, theme_weights, out_root, llm,
                                                           timer, alerts, funnel)
        with timer.step("selection"):
            funnel["follow_ups"] = mem.link_follow_ups(candidates, history, day, settings, embedder)
            pool, worthless = split_worthless(candidates)
            selected, rejected = select(pool, settings, embedder, history, day, feedback)
            rejected += worthless
            mem.save_reserve(out_root / RESERVE_FILE, [a for a, _ in rejected], day, settings)
        for rank, a in enumerate(selected, 1):  # the three best according to the balance are the dossiers
            a.dossier = rank if rank <= scr.DOSSIERS else 0
        funnel["kept"] = len(selected)
        report_extra["candidates"] = candidates
        report_extra["balance_stats"] = balance_stats(settings, history, selected, day, feedback)

        weather = None
        with timer.step("meteo"):
            try:
                weather = fetch_weather(day, settings, deps.weather_fetch)
            except Exception as exc:  # noqa: BLE001
                alerts.append(f"Météo indisponible ({type(exc).__name__}: {str(exc)[:80]})")

        dossiers: dict[str, dict] = {}
        ids = [a.id for a in selected]
        _build_content(day, selected, settings, deps, llm, alerts, script_stats, timer,
                       ids[:scr.DOSSIERS], ids[scr.DOSSIERS:], dossiers)
        script_stats.setdefault("fulltext_articles", 0)
        journal = _build_journal(day, selected, dossiers, settings, llm, alerts, timer)
        words = scr.word_count(journal)
        script_stats.update(script_words=words, script_minutes=round(scr.estimated_minutes(words), 1))
        order, week = scr.JOURNAL_SEGMENTS, None
        if weekly.is_sunday(day):  # the week's horoscope is read once, before the closing words
            week = _build_weekly(day, birth_path, settings, llm, alerts, timer)
            if week is not None:
                journal = {**journal, weekly.SEGMENT_ID: week[1]}
                order = scr.journal_segments(True)
        with timer.step("synthese"):
            segments = _build_radio(journal, folder, deps, settings, alerts, synth_durations, order)
        if week is not None:
            _write_weekly(out_root, week[0], segments)
        _write_dossiers(folder, selected, dossiers)
        edition = _edition(day, False, selected, weather, segments, alerts)
        record_edition(out_root / "historique.json", day, selected, keep_days=mem.keep_days(settings))
    except Exception as exc:  # noqa: BLE001 - fallback edition (F5)
        alerts.append(f"Échec de la génération, édition de secours : {type(exc).__name__}: {str(exc)[:120]}")
        edition = _edition(day, True, selected, None, [], alerts)
    _finish_report(folder, day, settings, funnel, selected, rejected, alerts, llm, started, script_stats, timer,
                   synth_durations, report_extra)
    (folder / "edition.json").write_text(json.dumps(edition, ensure_ascii=False, indent=1), encoding="utf-8")
    return edition


def _write_weekly(out_root: Path, doc: dict, segments: list[dict]) -> None:
    """``horoscope-semaine/{week_start}.json``: the document, with the audio of the journal's section."""
    seg = next((s for s in segments if s["id"] == weekly.SEGMENT_ID), None)
    if seg is not None:
        doc["audio"] = {"audio": seg["audio"], "duration_s": seg["duration_s"], "subtitles": seg["subtitles"]}
    target = out_root / weekly.FOLDER / f"{doc['week_start']}.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(doc, ensure_ascii=False, indent=1), encoding="utf-8")


def _write_dossiers(folder: Path, selected: list[Article], dossiers: dict[str, dict]) -> None:
    """Notes of the current dossiers, kept next to the edition: the 9:30 update rewrites the journal from them."""
    keep = {a.id: {"analyse": dossiers[a.id].get("analyse", {}), "notes_radio": dossiers[a.id].get("notes_radio", "")}
            for a in selected[:scr.DOSSIERS] if a.id in dossiers}
    (folder / DOSSIERS_FILE).write_text(json.dumps(keep, ensure_ascii=False, indent=1), encoding="utf-8")


# --- 9:30 update (F31) --------------------------------------------------------------------------------------

def _article_from_edition(d: dict, history: list) -> Article:
    """Article rebuilt from the contract (title, score, long version...) and, for the tags, from today's history."""
    a = Article(title=d["title"], excerpt=d.get("excerpt", ""), source=d["source"], theme=d["theme"], url=d["url"],
                lang=d.get("lang", "fr"), published_at=datetime.fromisoformat(d["published_at"]),
                paywall=bool(d.get("paywall", False)), also_covered_by=list(d.get("also_covered_by", [])))
    a.score = a.score_raw = float(d.get("score", 0.0))
    a.dossier = int(d.get("dossier", 0))
    a.long_summary = d.get("long_summary")
    a.summary = d.get("summary")
    a.follow_up = d.get("follow_up")
    for e in history:
        if e.url == a.url:
            a.tags, a.themes = list(e.tags), list(e.themes)
    return a


def _same_subject(new: Article, current: list[Article], settings: Settings, embedder: Embedder) -> int | None:
    """Index of the article of the day that ``new`` is about, else None.

    Same rule as « Nous vous en parlions » (23/12/2026): a shared tag or theme is not a subject. Two articles are on
    the same subject when they share proper names: one name and a similarity of at least ``cross_sim_threshold``,
    or two names and at least ``follow_up_sim_low``; a near-identical text (``same_story_sim``) needs no name.
    Otherwise two different stories ended up in one dossier."""
    cfg = memory_settings(settings)
    low = float(cfg["follow_up_sim_low"])
    vectors = embedder.embed([new.text, *[a.text for a in current]])
    best, best_sim = None, -1.0
    for i, a in enumerate(current):
        sim = float(vectors[0] @ vectors[i + 1])
        if sim < low:
            continue
        names = 0 if sim >= settings.same_story_sim else shared_names([new.title, new.excerpt], [a.title, a.excerpt])
        same = sim >= settings.same_story_sim or names >= 2 or (names == 1 and sim >= settings.cross_sim_threshold)
        if same and sim > best_sim:
            best, best_sim = i, sim
    return best


def update(day: date, settings: Settings, deps: Deps, feeds: list[Feed], theme_weights: dict[str, float],
           out_root: Path = OUTPUT_DIR, birth_path: Path | None = None) -> dict | None:
    """9:30 update: new collection; a clearly more important new article replaces the weakest article of the day
    (which goes to the reserve) or completes the article on the same subject. Only the touched dossier and the audio
    of the journal are redone (2 Flash calls at most); ``revision`` + 1. Returns None, writing nothing, when nothing
    changes (or when there is no usable edition to update: the caller then generates the whole day)."""
    started = clock.monotonic()
    folder = out_root / day.isoformat()
    try:
        edition = json.loads((folder / "edition.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    if edition.get("fallback") or not edition.get("articles"):
        return None
    alerts: list[str] = []
    llm = deps.llm or NoLLM()
    funnel: dict = {"update": True}
    script_stats: dict = {}
    timer = Timer()
    synth_durations: dict[str, float] = {}
    history_now = load_history(out_root / "historique.json")
    current = [_article_from_edition(d, [e for e in history_now if e.date == day]) for d in edition["articles"]]
    candidates, history, embedder, _ = _prepare(day, settings, deps, feeds, theme_weights, out_root, llm, timer,
                                                alerts, funnel, frozenset(a.url for a in current),
                                                use_reserve=False)
    candidates, _ = split_worthless(candidates)  # the AI note also guards the 9:30 replacement
    funnel["update_candidates"] = len(candidates)
    if not candidates:
        return None
    new = max(candidates, key=lambda a: (a.score, a.id))
    pool = range(scr.DOSSIERS, len(current)) if len(current) > scr.DOSSIERS else range(len(current))
    weakest = min(pool, key=lambda i: current[i].score)
    funnel["update_best_new"] = round(new.score, 3)
    funnel["update_weakest"] = round(current[weakest].score, 3)
    if new.score < current[weakest].score + settings.update_margin:
        return None  # nothing more important arrived: nothing is rewritten
    mem.link_follow_ups([new], history, day, settings, embedder)
    try:
        dossiers: dict[str, dict] = json.loads((folder / DOSSIERS_FILE).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        dossiers = {}
    extra_cross: dict[str, list[dict]] = {}
    removed: Article | None = None
    same = _same_subject(new, current, settings, embedder)
    if same is not None:  # complete the article of the same subject
        target = current[same]
        texts, text_alerts = fulltext.fetch_full_texts([new], settings, deps.page_fetch, delay_s=deps.page_delay_s)
        alerts += text_alerts
        extra_cross[target.id] = [{"source": new.source, "texte": texts.get(new.id) or new.excerpt}]
        if new.source not in target.also_covered_by and new.source != target.source:
            target.also_covered_by.append(new.source)
        selected = current
        dossier_ids = [target.id] if same < scr.DOSSIERS else []
        summary_ids = [] if same < scr.DOSSIERS else [target.id]
        funnel["update_action"] = f"complète « {target.title[:50]} »"
    else:  # replace the weakest, the new article takes its place by score
        removed = current[weakest]
        rest = [a for i, a in enumerate(current) if i != weakest]
        at = next((i for i, a in enumerate(rest) if a.score < new.score), len(rest))
        selected = rest[:at] + [new] + rest[at:]
        if at < scr.DOSSIERS:
            dossier_ids, summary_ids = [new.id], []
        else:
            dossier_ids, summary_ids = [], [new.id]
        funnel["update_action"] = f"remplace « {removed.title[:50]} » par « {new.title[:50]} »"
    for rank, a in enumerate(selected, 1):
        a.dossier = rank if rank <= scr.DOSSIERS else 0
    for aid in [k for k in dossiers if k not in {a.id for a in selected[:scr.DOSSIERS]}]:
        del dossiers[aid]  # an article pushed out of the top three keeps its long version, not its dossier
    # An article that moved up into the top three without notes would need a dossier too: only one is allowed.
    missing = [a.id for a in selected[:scr.DOSSIERS] if a.id not in dossiers and a.id not in dossier_ids]
    if missing:
        dossier_ids = [*dossier_ids, missing[0]]
        alerts.append("Mise à jour : un dossier sans notes a dû être refait")
    _build_content(day, selected, settings, deps, llm, alerts, script_stats, timer, dossier_ids, summary_ids, dossiers,
                   extra_cross)
    journal = _build_journal(day, selected, dossiers, settings, llm, alerts, timer)
    words = scr.word_count(journal)
    script_stats.update(script_words=words, script_minutes=round(scr.estimated_minutes(words), 1))
    with timer.step("synthese"):
        segments = _build_radio(journal, folder, deps, settings, alerts, synth_durations, scr.JOURNAL_SEGMENTS)
    # The Sunday horoscope section is not regenerated at 9:30: it stays in the journal, before the closing words.
    kept = next((s for s in edition.get("radio", {}).get("segments", []) if s.get("id") == weekly.SEGMENT_ID), None)
    if kept is not None:
        at = next((i for i, s in enumerate(segments) if s["id"] == "cloture"), len(segments))
        segments.insert(at, kept)
    _write_dossiers(folder, selected, dossiers)
    if removed is not None:
        # The reserve keeps its best scores only; the article just displaced must not be cut for the sake of the
        # night's rejects (it is rescored when it is offered again), so it enters at the top.
        removed.score = max(removed.score, 1.0)
        mem.add_to_reserve(out_root / RESERVE_FILE, [removed], day, settings)
    record_edition(out_root / "historique.json", day, selected, keep_days=mem.keep_days(settings))
    result = _edition(day, False, selected, edition.get("weather"), segments,
                      [*edition.get("alerts", []), *alerts], int(edition.get("revision", 1)) + 1,
                      datetime.now(PARIS).isoformat(timespec="seconds"), edition.get("generated_at"))
    # The update's report lists the articles it scored (the others, rebuilt from the edition, have no score detail)
    _finish_report(folder, day, settings, funnel, [a for a in selected if a.components], [], alerts, llm, started,
                   script_stats, timer, synth_durations, {"candidates": candidates}, name="rapport-maj")
    (folder / "edition.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    return result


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
    if isinstance(profile.get("portrait"), str):
        changes["reader_portrait"] = profile["portrait"].strip()[:4000]
    return replace(settings, **changes), birth_path


def run_stored(day: date, storage: Storage, settings: Settings, deps: Deps, feeds: list[Feed],
               theme_weights: dict[str, float], update_only: bool = False) -> dict | None:
    """Generate in a temporary folder, using the stored profile and history, then copy into the storage.

    ``update_only`` (9:30): read today's stored edition and update it; nothing is written when nothing changes
    (returns None, also when there is no usable edition to update)."""
    day_files = [f"{day.isoformat()}/edition.json", f"{day.isoformat()}/{DOSSIERS_FILE}"] if update_only else []
    with tempfile.TemporaryDirectory(prefix="suzette-") as tmp:
        work = Path(tmp)
        history = storage.read("historique.json")
        if history is not None:
            (work / "historique.json").write_bytes(history)
        for name in ["embeddings.npz", RESERVE_FILE, FEEDBACK_FILE, *archive_names(day, history),
                     *day_files]:
            data = storage.read(name)
            if data is not None:
                (work / name).parent.mkdir(parents=True, exist_ok=True)
                (work / name).write_bytes(data)
        settings, birth_path = apply_profile(load_profile(storage), settings, work)
        if update_only:
            edition = update(day, settings, deps, feeds, theme_weights, work, birth_path)
            if edition is None:
                return None
        else:
            edition = run(day, settings, deps, feeds, theme_weights, work, birth_path)
        # The votes are only read here: the API may record a new one during the generation.
        for f in sorted(p for p in work.rglob("*") if p.is_file() and p.suffix != ".yaml" and p.name != FEEDBACK_FILE):
            storage.write(f.relative_to(work).as_posix(), f.read_bytes())
    return edition


def _stored_edition_usable(storage: Storage, day: date) -> bool:
    data = storage.read(f"{day.isoformat()}/edition.json")
    try:
        edition = json.loads(data.decode("utf-8")) if data else None
    except ValueError:
        return False
    return bool(edition) and not edition.get("fallback") and bool(edition.get("articles"))


def make_llm(settings: Settings, max_calls: int, max_flash_calls: int) -> LLM:
    """The configured AI (``llm_provider``), or NoLLM when its key is missing (template fallback)."""
    if os.environ.get("SUZETTE_IA", settings.llm_provider) == "nemotron":
        return NemotronLLM(settings.nemotron_model, max_calls, fallback_model=settings.nemotron_fallback_model,
                           max_flash_calls=max_flash_calls) if os.environ.get("NVIDIA_API_KEY") else NoLLM()
    backup = NemotronLLM(settings.nemotron_model, max_calls, fallback_model=settings.nemotron_fallback_model) \
        if settings.llm_backup == "nemotron" and os.environ.get("NVIDIA_API_KEY") else None
    if not os.environ.get("GEMINI_API_KEY"):
        # No Gemini key: the backup alone (same budget), otherwise the template script.
        return NemotronLLM(settings.nemotron_model, max_calls, fallback_model=settings.nemotron_fallback_model,
                           max_flash_calls=max_flash_calls) if backup else NoLLM()
    return GeminiLLM(settings.gemini_model, max_calls, fallback_model=settings.gemini_fallback_model,
                     max_flash_calls=max_flash_calls, backup=backup)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Génère l'édition quotidienne The Suzette Time")
    parser.add_argument("--date", required=True, help="AAAA-MM-JJ ou « today » (date de Paris)")
    parser.add_argument("--out", type=Path, default=None,
                        help="dossier local (sinon SUZETTE_STOCKAGE : dossier ou gs://compartiment)")
    parser.add_argument("--mise-a-jour", action="store_true",
                        help="mise à jour de 9 h 30 : relit l'édition du jour, remplace ou complète un article")
    args = parser.parse_args(argv)
    day = datetime.now(PARIS).date() if args.date == "today" else date.fromisoformat(args.date)
    settings = load_settings()
    feeds, theme_weights = load_sources()
    settings = with_feed_reliability(settings, feeds)
    storage = LocalStorage(args.out) if args.out else open_storage()
    # No usable edition to update (night run failed): the whole day is generated, with the full budget.
    updating = args.mise_a_jour and _stored_edition_usable(storage, day)
    calls = (settings.update_max_llm_calls, settings.update_max_flash_calls) if updating \
        else (settings.max_llm_calls, settings.max_flash_calls)
    llm = make_llm(settings, *calls)
    t0 = clock.monotonic()
    edition = run_stored(day, storage, settings, Deps(llm=llm), feeds, theme_weights, update_only=updating)
    if edition is None:
        print("Mise à jour de 9 h 30 : aucun changement, rien n'est réécrit")
        return 0
    print(f"Édition {edition['date']} (révision {edition['revision']}) écrite dans le stockage en "
          f"{clock.monotonic() - t0:.0f} s ({len(edition['articles'])} articles, secours : {edition['fallback']}, "
          f"alertes : {len(edition['alerts'])}, appels IA : {getattr(llm, 'calls', 0)})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
