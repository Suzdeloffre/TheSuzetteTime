"""Settings and sources loading."""
from __future__ import annotations

from dataclasses import replace, asdict, dataclass, field, fields
from pathlib import Path
from typing import Any

import yaml

ROOT = Path(__file__).resolve().parents[1]
CONFIG_DIR = ROOT / "config"
OUTPUT_DIR = ROOT / "sortie"
MODELS_DIR = ROOT / "modeles"

DEFAULT_WEIGHTS = {"interest": 0.25, "novelty": 0.25, "importance": 0.20, "freshness": 0.10,
                   "source": 0.10, "rotation": 0.10, "redundancy": 0.10, "balance": 0.0}


@dataclass
class Settings:
    max_articles: int = 6
    max_per_theme: int = 2
    # Diversity of sources (A-164): at most this many articles of one source in an edition (0 = no limit);
    # ``max_per_source_by_theme`` overrides it for a theme (e.g. {region_bfc: 2})
    max_per_source: int = 1
    max_per_source_by_theme: dict[str, int] = field(default_factory=dict)
    # Rotation of sources between days (A-165): a source kept in the last ``source_rotation_days`` days loses
    # ``source_rotation_penalty`` of score per article kept, at most ``source_rotation_cap`` (0 days = off)
    source_rotation_days: int = 3
    source_rotation_penalty: float = 0.05
    source_rotation_cap: float = 0.15
    # Articles that are not one subject or not news (A-163), see filter.content_exclusion (keys in reglages.yaml)
    content_exclusions: dict[str, Any] = field(default_factory=dict)
    min_themes: int = 3
    weights: dict[str, float] = field(default_factory=lambda: dict(DEFAULT_WEIGHTS))
    # Windows: older articles are dropped at collection. News (themes outside deep_themes) and deep themes.
    news_window_days: int = 5
    deep_window_days: int = 15
    # Freshness F is 1 up to these ages, then falls gradually to 0 at the end of the window
    news_full_hours: int = 24
    deep_full_days: int = 2
    freshness_curve: str = "cosine"  # "cosine" (soft, no kink) or "linear"
    # Importance G: grows with the number of similar titles (similarity from this value), 5 titles or more = 1
    importance_sim_threshold: float = 0.7
    deep_themes: list[str] = field(default_factory=lambda: [
        "sciences_nature", "couture_crochet_broderie", "art", "psychologie"])
    novelty_days: int = 7
    novelty_sim_low: float = 0.55
    novelty_sim_high: float = 0.90
    duplicate_threshold: float = 0.80
    # Similarity from which a free article is "the same subject" as a retained paywalled one (below duplicate_threshold)
    cross_sim_threshold: float = 0.68
    # 9:30 update: similarity from which two texts are the same story even without a shared proper name (23/12/2026)
    same_story_sim: float = 0.90
    # Representative of a subject: the most reliable non-paywalled article (False: the most reliable, paywalled or not)
    prefer_free_representative: bool = True
    redundancy_sim_low: float = 0.40
    redundancy_sim_high: float = 0.90
    rotation_cap_days: int = 7
    shortlist_size: int = 25
    default_reliability: float = 0.7
    source_reliability: dict[str, float] = field(default_factory=dict)
    theme_weights: dict[str, float] = field(default_factory=dict)
    disabled_sources: list[str] = field(default_factory=list)
    blacklist_sources: list[str] = field(default_factory=list)
    blacklist_domains: list[str] = field(default_factory=list)
    fetch_timeout_s: float = 15
    collect_deadline_s: float = 90
    collect_workers: int = 16
    max_entries_per_feed: int = 30
    weather: dict[str, Any] = field(default_factory=lambda: {
        "place": "Besançon", "latitude": 47.2378, "longitude": 6.0241, "timezone": "Europe/Paris"})
    gemini_model: str = "gemini-flash-latest"
    gemini_fallback_model: str = "gemini-flash-lite-latest"
    # AI provider: gemini (GEMINI_API_KEY) or nemotron (NVIDIA_API_KEY, build.nvidia.com); same budget and tiers
    llm_provider: str = "gemini"
    # V3: backup of an overloaded Gemini, in place of Flash-Lite: nemotron (when NVIDIA_API_KEY is set) or none
    llm_backup: str = "nemotron"
    nemotron_model: str = "nvidia/nemotron-3-ultra-550b-a55b"
    nemotron_fallback_model: str = "nvidia/nemotron-3.5-lightning-30b-a3b"
    # Gemini free tier (V2, F31/F32): at most 10 calls a day, 6 of them on the main (Flash) model. The night
    # edition may use all of it but the update budget; the 9:30 update has its own, smaller limits.
    max_llm_calls: int = 10
    # Topics the reader does not want (11 December: an airline IT outage in Japan): the AI triage notes them 0.15 at
    # most, under the 0.2 that excludes an article (A-146).
    low_interest_topics: list[str] = field(default_factory=list)
    # Kinds of articles the reader wants more of (31/12/2026: « plus de sujets de fond »), sent to the triage
    deep_preferences: list[str] = field(default_factory=list)
    # Reader's own portrait (profile field "portrait", written in the app); empty = none
    reader_portrait: str = ""
    max_flash_calls: int = 6
    update_max_llm_calls: int = 3
    update_max_flash_calls: int = 2
    # 9:30 update: a new article must beat the weakest one of the day by this margin (score 0-1) to enter
    update_margin: float = 0.08
    # Gemini reasoning effort: off, minimal, low, medium or high (see llm.py)
    thinking_triage: str = "off"
    thinking_script: str = "low"  # the journal (radio) script
    thinking_dossier: str = "low"
    thinking_summaries: str = "off"
    thinking_horoscope: str = "low"  # the weekly horoscope (Sundays)
    embedding_model: str = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
    voice_model: str = "fr_FR-siwis-medium"
    # V2: one block per stage, keys and defaults defined by the stage's own module
    classification: dict[str, Any] = field(default_factory=dict)  # lot A, suzette/classify.py (F25, F26)
    balance: dict[str, Any] = field(default_factory=dict)  # lot B, suzette/balance.py (F27, F28)
    memory: dict[str, Any] = field(default_factory=dict)  # lot C, suzette/memory.py (F29, F30)

    def snapshot(self) -> dict[str, Any]:
        """Copy of the settings, for the report (contains no secret)."""
        return asdict(self)


@dataclass
class Feed:
    name: str
    url: str
    lang: str
    theme: str
    paywall: bool = False
    # Reliability of the source (0-1), set in sources.yaml; None = default_reliability.
    reliability: float | None = None


def load_settings(path: Path | None = None) -> Settings:
    path = path or CONFIG_DIR / "reglages.yaml"
    settings = Settings()
    if path.exists():
        data = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
        known = {f.name for f in fields(Settings)}
        for key, value in data.items():
            if key not in known:
                raise ValueError(f"Réglage inconnu : {key}")
            setattr(settings, key, value)
    settings.weights = {**DEFAULT_WEIGHTS, **settings.weights}
    return settings


def load_sources(path: Path | None = None) -> tuple[list[Feed], dict[str, float]]:
    """Return the feeds and the weight (priority) of each theme."""
    path = path or CONFIG_DIR / "sources.yaml"
    data = yaml.safe_load(path.read_text(encoding="utf-8"))
    feeds: list[Feed] = []
    weights: dict[str, float] = {}
    for theme, block in data["themes"].items():
        weights[theme] = float(block["weight"])
        for f in block["feeds"]:
            rel = f.get("reliability")
            feeds.append(Feed(f["name"], f["url"], f.get("lang", "fr"), theme, bool(f.get("paywall", False)),
                              float(rel) if rel is not None else None))
    return feeds, weights


def with_feed_reliability(settings: Settings, feeds: list[Feed]) -> Settings:
    """Reliability from sources.yaml, overridden by ``source_reliability`` in reglages.yaml."""
    from_feeds = {f.name: f.reliability for f in feeds if f.reliability is not None}
    return replace(settings, source_reliability={**from_feeds, **settings.source_reliability})
