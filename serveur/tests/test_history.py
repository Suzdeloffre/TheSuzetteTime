"""History format (F29): old format read without loss, monthly archive instead of deletion."""
import json
from datetime import date

from suzette.history import load_history, record_edition
from tests.conftest import make_article

DAY = date(2026, 12, 9)


def test_A96_old_format_is_read_without_loss(tmp_path):
    p = tmp_path / "historique.json"
    p.write_text(json.dumps({"entries": [{"date": "2026-12-01", "title": "Vieux", "theme": "art", "url": "u"}]}),
                 encoding="utf-8")
    [e] = load_history(p)
    assert (e.date, e.title, e.theme, e.url) == (date(2026, 12, 1), "Vieux", "art", "u")
    assert e.source == "" and e.tags == [] and e.themes == [] and e.summary == "" and e.excerpt == ""
    record_edition(p, DAY, [])  # rewriting keeps the old entry
    assert [x.title for x in load_history(p)] == ["Vieux"]


def test_A96_new_fields_are_recorded(tmp_path):
    p = tmp_path / "historique.json"
    a = make_article("Titre", excerpt="Extrait", source="Le Monde", summary={"text": "Résumé écrit", "sources": []})
    a.tags, a.themes = ["election"], ["france"]
    record_edition(p, DAY, [a])
    [e] = load_history(p)
    assert (e.source, e.summary, e.excerpt, e.tags, e.themes) == ("Le Monde", "Résumé écrit", "Extrait",
                                                                   ["election"], ["france"])


def test_A96_entries_older_than_keep_days_are_archived_not_deleted(tmp_path):
    p = tmp_path / "historique.json"
    p.write_text(json.dumps({"entries": [
        {"date": "2026-10-20", "title": "Ancien", "theme": "art", "url": "a"},
        {"date": "2026-11-20", "title": "Récent", "theme": "art", "url": "b"}]}), encoding="utf-8")
    record_edition(p, DAY, [make_article("Du jour")])
    assert [e.title for e in load_history(p)] == ["Récent", "Du jour"]
    archive = tmp_path / "archives" / "historique-2026-10.json"
    assert [e.title for e in load_history(archive)] == ["Ancien"]
    record_edition(p, DAY, [make_article("Du jour")])
    assert len(load_history(archive)) == 1  # no duplicate in the archive


def test_A96_keep_days_is_a_parameter(tmp_path):
    p = tmp_path / "historique.json"
    record_edition(p, date(2026, 12, 1), [make_article("A")])
    record_edition(p, DAY, [make_article("B")], keep_days=5)
    assert [e.title for e in load_history(p)] == ["B"]
    assert [e.title for e in load_history(tmp_path / "archives" / "historique-2026-12.json")] == ["A"]
