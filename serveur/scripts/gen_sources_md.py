"""Generate docs/sources.md from serveur/config/sources.yaml."""
from pathlib import Path
import yaml

ROOT = Path(__file__).resolve().parents[2]
LABELS = {
    "voyage": "Voyage", "region_bfc": "Région Bourgogne-Franche-Comté", "france": "France",
    "international_geo": "International et géopolitique", "sciences_nature": "Sciences (revue Nature)",
    "f1": "Formule 1", "moto": "Moto", "mecanique": "Mécanique", "informatique": "Informatique",
    "innovation": "Innovation", "economie_alternative": "Économie alternative", "psychologie": "Psychologie",
    "luxe": "Luxe", "hotellerie_luxe": "Hôtellerie de luxe", "mode": "Mode",
    "couture_crochet_broderie": "Couture, crochet et broderie", "art": "Art",
}


def render(data: dict) -> str:
    themes = data["themes"]
    total = sum(len(t["feeds"]) for t in themes.values())
    out = [
        "# The Suzette Time — sources",
        "",
        "Fichier généré par `serveur/scripts/gen_sources_md.py` depuis `serveur/config/sources.yaml` : "
        "modifier le YAML, puis relancer le script.",
        "",
        f"{total} flux RSS ou Atom, {len(themes)} thèmes, vérifiés le 2 décembre 2026 (réponse correcte et article récent).",
        "Le poids est la priorité de départ du thème (0 à 1), réglable dans l'application. "
        "« Payant » : articles souvent réservés aux abonnés ; le journal affiche alors l'extrait du flux et le lien.",
        "",
        "Pas de flux utilisable trouvé : AutoHebdo, Hospitality ON, The Business of Fashion (réponse 403), magazine GEO, National Geographic, Usbek & Rica, FashionNetwork, "
        "L'Hôtellerie Restauration, Routard, Lonely Planet, ici Besançon (ex-France Bleu).",
        "",
        "Horoscope : aucune source fiable ; il est calculé (éphémérides, calendrier chinois) puis rédigé par l'IA, "
        "en divertissement (exigence F22).",
    ]
    for key, theme in sorted(themes.items(), key=lambda kv: -kv[1]["weight"]):
        out += ["", f"## {LABELS.get(key, key)} (poids {theme['weight']:.1f})", "",
                "| Source | Langue | Payant | Flux |", "| --- | --- | --- | --- |"]
        for f in theme["feeds"]:
            out.append(f"| {f['name']} | {f['lang'].upper()} | {'oui' if f.get('paywall') else ''} | <{f['url']}> |")
    return "\n".join(out) + "\n"


if __name__ == "__main__":
    data = yaml.safe_load((ROOT / "serveur/config/sources.yaml").read_text(encoding="utf-8"))
    (ROOT / "docs/sources.md").write_text(render(data), encoding="utf-8")
    print("docs/sources.md written")
