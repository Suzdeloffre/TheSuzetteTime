"""Selection report: rapport.json and rapport.md."""
from __future__ import annotations

import json
from datetime import date
from pathlib import Path

from .config import Settings
from .models import Article

TERMS = [("interest", "I"), ("novelty", "N"), ("importance", "G"), ("freshness", "F"), ("source", "R"),
         ("rotation", "T"), ("redundancy", "D")]


def kept_reason(a: Article) -> str:
    c = a.components
    bits = []
    if c["interest"] >= 0.7:
        bits.append("fort intérêt")
    if c["novelty"] >= 0.9:
        bits.append("information nouvelle")
    if a.also_covered_by:
        bits.append(f"couvert par {1 + len(a.also_covered_by)} sources")
    if c["rotation"] >= 0.9:
        bits.append("thème absent depuis longtemps")
    return ", ".join(bits).capitalize() or "Meilleur compromis de score"


def build_report(day: date, settings: Settings, funnel: dict, kept: list[Article],
                 rejected: list[tuple[Article, str]], alerts: list[str], llm_calls: int,
                 duration_s: float, extra: dict | None = None) -> dict:
    return {
        "date": day.isoformat(),
        "settings_snapshot": settings.snapshot(),
        "duration_s": round(duration_s, 1),
        "llm_calls": llm_calls,
        "funnel": funnel,
        "kept": [{"title": a.title, "source": a.source, "theme": a.theme, "url": a.url,
                  "score": round(a.score, 3), "score_raw": round(a.score_raw, 4),
                  "similar_titles": a.similar_titles,
                  "components": {k: round(v, 3) for k, v in a.components.items()},
                  "llm_importance": a.llm_importance, "reason": kept_reason(a)} for a in kept],
        "rejected_top": [{"title": a.title, "source": a.source, "theme": a.theme, "score": round(a.score, 3),
                          "reason": reason} for a, reason in rejected[:10]],
        "alerts": list(alerts),
        **(extra or {}),
    }


STEP_LABELS = {"collecte": "Collecte des flux", "filtre_doublons": "Filtre et doublons (dont embeddings)",
               "embeddings_score": "Score et liste restreinte", "tri_ia": "Tri par l'IA", "selection": "Sélection",
               "meteo": "Météo", "textes_complets": "Textes complets", "script_ia": "Script par l'IA",
               "synthese": "Synthèse vocale"}


def _durations_md(d: dict | None) -> list[str]:
    if not d:
        return []
    out = ["", "## Durées", ""]
    for key, value in d.items():
        if isinstance(value, dict):
            detail = ", ".join(f"{k} {v:.1f} s" for k, v in value.items())
            out.append(f"- Synthèse, détail par rubrique : {detail}")
        else:
            out.append(f"- {STEP_LABELS.get(key, key)} : {value:.1f} s")
    return out


def _ai_md(usage: list[dict] | None) -> list[str]:
    if not usage:
        return []
    out = ["", "## IA", ""]
    for u in usage:
        out.append(f"- {u.get('step') or 'appel'} ({u['model']}, réflexion « {u['thinking']} ») : "
                   f"{u['prompt_tokens']} jetons en entrée, {u['output_tokens']} en sortie, "
                   f"{u['thoughts_tokens']} de réflexion, {u['total_tokens']} au total, {u['duration_s']} s")
    out.append(f"- Total : {sum(u['total_tokens'] for u in usage)} jetons")
    return out


def render_markdown(r: dict) -> str:
    f = r["funnel"]
    out = [f"# Rapport de sélection du {r['date']}", "",
           f"Durée de génération : {r['duration_s']} s. Appels IA : {r['llm_calls']}.", "",
           "## Entonnoir", ""]
    out += [f"- {k} : {v}" for k, v in f.items()]
    out += ["", "## Articles retenus", ""]
    for i, a in enumerate(r["kept"], 1):
        detail = " ; ".join(f"{sym}={a['components'][k]:.2f}" for k, sym in TERMS)
        out += [f"{i}. **{a['title']}** ({a['source']}, {a['theme']}), score {a['score']:.2f}",
                f"   - Termes : {detail}", f"   - Raison : {a['reason']}"]
        if a.get("llm_importance") is not None:
            out.append(f"   - Note d'importance de l'IA : {a['llm_importance']:.2f}")
    out += ["", "## Meilleurs refusés", ""]
    out += [f"- {a['title']} ({a['source']}, score {a['score']:.2f}) : {a['reason']}" for a in r["rejected_top"]] \
        or ["- Aucun"]
    out += _durations_md(r.get("durations_s")) + _ai_md(r.get("ai_usage"))
    out += ["", "## Alertes", ""]
    out += [f"- {x}" for x in r["alerts"]] or ["- Aucune"]
    out += ["", "## Réglages utilisés", "", "```json", json.dumps(r["settings_snapshot"], ensure_ascii=False, indent=1),
            "```", ""]
    return "\n".join(out)


def write_report(folder: Path, report: dict) -> None:
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "rapport.json").write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")
    (folder / "rapport.md").write_text(render_markdown(report), encoding="utf-8")
