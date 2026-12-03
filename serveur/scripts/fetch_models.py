"""Download the models used by the server into serveur/modeles/ (ignored by git). Needs the network once."""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from suzette.config import load_settings  # noqa: E402

settings = load_settings()
# French voice only: the <en> passages are read by it, from raw phonemes
subprocess.run([sys.executable, "-m", "piper.download_voices", settings.voice_model,
                "--download-dir", str(ROOT / "modeles" / "piper")], check=True)
from suzette.embed import FastEmbedder  # noqa: E402
FastEmbedder(settings.embedding_model).embed(["test"])
print("Modèles prêts dans", ROOT / "modeles")
