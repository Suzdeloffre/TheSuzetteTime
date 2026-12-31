"""Seven-day balance between families of themes (F27) and thumbs up/down feedback (F28).

A family that is behind its target share over the last days gets a bonus, a family that is ahead gets a malus.
The value is dynamic: ``selection.select`` calls ``BalanceState.add`` after each retained article.
Settings: the ``balance`` block of reglages.yaml, merged over ``DEFAULTS`` below.
"""
from __future__ import annotations

import json
from collections import Counter
from datetime import date, timedelta
from pathlib import Path
from typing import Any, Iterable

OTHER = "other"

# Family -> themes (identifiers from sources.yaml)
DEFAULT_FAMILIES: dict[str, list[str]] = {
    "art_culture": ["art", "musique", "danse", "architecture_design", "mode", "couture_crochet_broderie", "luxe",
                    "animes_bd_series"],
    "science_innovation_ecology": ["sciences_nature", "environnement", "informatique", "innovation", "psychologie",
                                   "verification_faits"],
    "economy": ["economie_alternative", "economie_finance"],
    "international": ["international_geo"],
    "travel_lifestyle": ["voyage", "hotellerie_luxe"],
    "motorsport_mechanics": ["f1", "moto", "mecanique"],
    "french_politics": ["france"],
    "region_bfc": ["region_bfc"],
}
# Target shares in percent (sum 100); the family OTHER (unlisted themes) is at 0
DEFAULT_SHARES: dict[str, float] = {
    "art_culture": 20, "science_innovation_ecology": 25, "economy": 15, "international": 10,
    "travel_lifestyle": 10, "motorsport_mechanics": 10, "french_politics": 5, "region_bfc": 5}
LABELS = {
    "art_culture": "Art et culture", "science_innovation_ecology": "Sciences, innovation, écologie",
    "economy": "Économie", "international": "International et géopolitique",
    "travel_lifestyle": "Voyage et art de vivre", "motorsport_mechanics": "F1, moto, mécanique",
    "french_politics": "Politique française", "region_bfc": "Région Bourgogne-Franche-Comté", OTHER: "Autres"}

DEFAULTS: dict[str, Any] = {
    "window_days": 7,          # the day itself and the 6 days before
    # Gap (in articles) between the target count and the actual count that moves the value from 0.5 to 1 or 0
    "span": 1.5,
    "feedback": {
        "step": 2.0,           # points of share moved by one vote today
        "half_life_days": 30,  # a vote counts half as much after this many days
        "min_ratio": 0.5,      # a family never goes under half of its base share ...
        "max_ratio": 2.0,      # ... nor over twice
        "source_step": 0.03,   # value moved per vote on a source (summed, decaying)
        "source_cap": 0.10,    # |source bias| never exceeds this
    },
}


def balance_config(settings) -> dict[str, Any]:
    """Defaults merged with ``settings.balance`` (keys ``families``, ``shares``, ``window_days``, ``span``, ``feedback``)."""
    user = getattr(settings, "balance", None) or {}
    cfg = {**DEFAULTS, **{k: v for k, v in user.items() if k != "feedback"}}
    cfg["feedback"] = {**DEFAULTS["feedback"], **(user.get("feedback") or {})}
    cfg["families"] = user.get("families") or DEFAULT_FAMILIES
    cfg["shares"] = user.get("shares") or DEFAULT_SHARES
    return cfg


def family_of(theme: str, cfg: dict[str, Any]) -> str:
    for name, themes in cfg["families"].items():
        if theme in themes:
            return name
    return OTHER


# --- feedback (F28) ---------------------------------------------------------------------------------------

# What a vote moves, according to its reason
BOTH = "family_and_source"  # also the case of a vote without a reason
SOURCE_ONLY = "source_only"
NO_EFFECT = "none"          # only counted in the report

# Reasons of a vote, table "Raisons du vote" of docs/contrat-edition.md (read by the API, the weights and the report):
# identifier -> (vote it goes with, effect on the weights, label shown to the user)
REASONS: dict[str, tuple[int, str, str]] = {
    "pas_mon_sujet": (-1, BOTH, "pas mon sujet"),
    "trop_court": (-1, SOURCE_ONLY, "trop court"),
    "manque_contexte": (-1, SOURCE_ONLY, "pas assez de contexte"),
    "superficiel": (-1, SOURCE_ONLY, "superficiel"),
    "confus": (-1, SOURCE_ONLY, "confus ou mal expliqué"),
    "partial": (-1, SOURCE_ONLY, "partial"),
    "liste": (-1, SOURCE_ONLY, "liste"),
    "pub": (-1, SOURCE_ONLY, "pub"),
    "deja_vu": (-1, NO_EFFECT, "déjà vu"),
    "trop_loin": (-1, NO_EFFECT, "trop loin de moi"),
    "bon_sujet": (1, BOTH, "bon sujet"),
    "interessant": (1, BOTH, "intéressant"),
    "complet": (1, SOURCE_ONLY, "complet"),
    "original": (1, SOURCE_ONLY, "original"),
    "instructif": (1, SOURCE_ONLY, "instructif"),
    "bien_raconte": (1, SOURCE_ONLY, "bien raconté"),
    "utile": (1, SOURCE_ONLY, "utile au quotidien"),
    "leger": (1, SOURCE_ONLY, "léger"),
}


def _reason(vote: dict) -> str | None:
    """Known reason of a stored vote, else None."""
    reason = vote.get("raison")
    return reason if isinstance(reason, str) and reason in REASONS else None


def vote_effect(vote: dict) -> str:
    reason = _reason(vote)
    return REASONS[reason][1] if reason else BOTH


def reason_counts(feedback: Iterable[dict] | None, cfg: dict[str, Any]) -> dict[str, dict]:
    """Number of votes per reason, by family of themes and by source; votes without a reason are left out."""
    families: dict[str, Counter[str]] = {}
    sources: dict[str, Counter[str]] = {}
    for v in feedback or []:
        reason = _reason(v)
        if not reason:
            continue
        families.setdefault(family_of(v.get("theme", ""), cfg), Counter())[reason] += 1
        if v.get("source"):
            sources.setdefault(v["source"], Counter())[reason] += 1
    return {"families": {k: dict(c) for k, c in families.items()},
            "sources": {k: dict(c) for k, c in sources.items()}}


def load_feedback(path: Path) -> list[dict]:
    """Votes read from retours.json (``{"votes": {article_id: {...}}}``); missing or broken file gives []."""
    try:
        return parse_feedback(Path(path).read_bytes())
    except OSError:
        return []


def parse_feedback(raw: bytes | None) -> list[dict]:
    """Same as ``load_feedback`` for the content of the file (storage ``read``). Cancelled votes (0) are dropped."""
    if not raw:
        return []
    try:
        votes = json.loads(raw.decode("utf-8")).get("votes", {})
        return [v for v in votes.values() if isinstance(v, dict) and v.get("vote") in (1, -1)]
    except (ValueError, AttributeError):
        return []


def _decay(vote_date: str, day: date, half_life_days: float) -> float:
    try:
        age = max((day - date.fromisoformat(vote_date)).days, 0)
    except (ValueError, TypeError):
        return 0.0
    return 0.5 ** (age / max(half_life_days, 1e-9))


def balance_share_base(cfg: dict[str, Any]) -> dict[str, float]:
    total = sum(float(v) for v in cfg["shares"].values()) or 1.0
    return {k: float(v) * 100.0 / total for k, v in cfg["shares"].items()}


def adjusted_shares(settings, feedback: Iterable[dict] | None, day: date) -> dict[str, float]:
    """Target shares in percent (sum 100) moved by the votes, bounded to [min_ratio, max_ratio] of the base share."""
    cfg = balance_config(settings)
    fb = cfg["feedback"]
    base = balance_share_base(cfg)
    delta: Counter[str] = Counter()
    for v in feedback or []:
        fam = family_of(v.get("theme", ""), cfg)
        if fam in base and vote_effect(v) == BOTH:
            delta[fam] += fb["step"] * v["vote"] * _decay(v.get("date", ""), day, fb["half_life_days"])
    lo = {k: base[k] * fb["min_ratio"] for k in base}
    hi = {k: base[k] * fb["max_ratio"] for k in base}
    shares = {k: min(max(base[k] + delta[k], lo[k]), hi[k]) for k in base}
    # Renormalise to 100 while keeping the bounds: clamped families stay fixed, the others absorb the difference.
    fixed: set[str] = set()
    for _ in range(len(base) + 1):
        free = [k for k in shares if k not in fixed]
        rest = 100.0 - sum(shares[k] for k in fixed)
        s = sum(shares[k] for k in free)
        if not free or s <= 0:
            break
        scaled = {k: shares[k] * rest / s for k in free}
        bad = [k for k in free if scaled[k] < lo[k] - 1e-9 or scaled[k] > hi[k] + 1e-9]
        if not bad:
            shares.update(scaled)
            break
        for k in bad:
            shares[k] = min(max(scaled[k], lo[k]), hi[k])
            fixed.add(k)
    return shares


def source_bias(feedback: Iterable[dict] | None, source: str, day: date, cfg: dict[str, Any]) -> float:
    """Small bonus/malus for a source from its votes, decaying, capped."""
    fb = cfg["feedback"]
    total = sum(fb["source_step"] * v["vote"] * _decay(v.get("date", ""), day, fb["half_life_days"])
                for v in feedback or [] if v.get("source") == source and vote_effect(v) != NO_EFFECT)
    return max(-fb["source_cap"], min(fb["source_cap"], total))


# --- balance ----------------------------------------------------------------------------------------------

def _clip01(x: float) -> float:
    return max(0.0, min(1.0, float(x)))


class BalanceState:
    """Counts per family over the window (history + articles already chosen today) and the resulting values."""

    def __init__(self, settings, history, day: date | None = None, feedback: Iterable[dict] | None = None):
        self.cfg = balance_config(settings)
        self.day = day or date.today()
        self.feedback = list(feedback or [])
        self.shares = adjusted_shares(settings, self.feedback, self.day)
        start = self.day - timedelta(days=self.cfg["window_days"] - 1)
        self.counts: Counter[str] = Counter(
            family_of(e.theme, self.cfg) for e in history or [] if start <= e.date < self.day)

    def add(self, theme: str) -> None:
        self.counts[family_of(theme, self.cfg)] += 1

    def value(self, theme: str, source: str = "") -> float:
        """0..1: above 0.5 when the family is behind its share, below when it is ahead."""
        fam = family_of(theme, self.cfg)
        n = sum(self.counts.values()) + 1  # the article about to be chosen
        span = self.cfg["span"]
        share = self.shares.get(fam, 0.0)
        if share <= 0:  # unlisted themes: low from the start, lower with each article
            v = 0.25 - self.counts[fam] / (2 * span)
        else:
            v = 0.5 + (share / 100.0 * n - self.counts[fam]) / (2 * span)
        return _clip01(v + source_bias(self.feedback, source, self.day, self.cfg))

    def stats(self) -> dict[str, dict]:
        n = sum(self.counts.values())
        base = balance_share_base(self.cfg)
        fams = list(self.shares) + ([OTHER] if self.counts.get(OTHER) else [])
        return {f: {"label": LABELS.get(f, f), "count": self.counts.get(f, 0),
                    "share": round(100.0 * self.counts.get(f, 0) / n, 1) if n else 0.0,
                    "target": round(base.get(f, 0.0), 1), "adjusted_target": round(self.shares.get(f, 0.0), 1)}
                for f in fams}


def balance_values(articles, settings, history, day: date | None = None, feedback=None) -> list[float]:
    """Static values (before any selection) for the scoring stage."""
    state = BalanceState(settings, history, day, feedback)
    return [state.value(a.theme, a.source) for a in articles]


def balance_stats(settings, history, selected, day: date | None = None, feedback=None) -> dict:
    """For the report: shares per family over the week, today's articles included."""
    state = BalanceState(settings, history, day, feedback)
    for a in selected:
        state.add(a.theme)
    return {"window_days": state.cfg["window_days"], "total": sum(state.counts.values()),
            "families": state.stats(), "votes": len(state.feedback),
            "reasons": reason_counts(state.feedback, state.cfg)}
