import re
import subprocess
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
PATTERNS = {
    "clé Google (AIza)": re.compile(r"AIza[0-9A-Za-z_\-]{35}"),
    "clé Google (AQ.)": re.compile(r"\bAQ\.[0-9A-Za-z_\-]{40,}"),
    "clé privée": re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    "clé privée JSON": re.compile(r'"private_key"\s*:\s*"-----'),
    "GEMINI_API_KEY affectée": re.compile(r"GEMINI_API_KEY\s*=\s*['\"]?[A-Za-z0-9_.\-]{20,}"),
    "jeton générique": re.compile(r"\b(?:sk-[A-Za-z0-9]{32,}|ghp_[A-Za-z0-9]{30,})"),
}
FORBIDDEN_NAMES = re.compile(r"(^|/)(naissance\.yaml|\.env|[^/]*\.env|[^/]*\.jks|local\.properties|"
                             r"[^/]*-firebase-adminsdk-[^/]*\.json)$")


def _files() -> list[str]:
    out = subprocess.run(["git", "ls-files", "--cached", "--others", "--exclude-standard"], cwd=REPO,
                         capture_output=True, text=True, check=True).stdout
    return [f for f in out.splitlines() if (REPO / f).is_file()]


def test_no_secrets_committed():
    problems = []
    for name in _files():
        if FORBIDDEN_NAMES.search(name):
            problems.append(f"fichier interdit : {name}")
            continue
        try:
            text = (REPO / name).read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        for label, pattern in PATTERNS.items():
            if pattern.search(text):
                problems.append(f"{label} dans {name}")
    assert not problems, problems


def test_birth_example_is_the_only_birth_file():
    names = [Path(f).name for f in _files()]
    assert "naissance.yaml" not in names and "naissance.exemple.yaml" in names
    assert (REPO / ".gitignore").read_text(encoding="utf-8").count("serveur/config/naissance.yaml") == 1
