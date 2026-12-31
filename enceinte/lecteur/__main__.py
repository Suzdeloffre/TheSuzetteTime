"""python3 -m lecteur: reads its settings from the environment and its secrets from files."""
import logging
import os
import signal
import sys
import threading
from pathlib import Path

from .api import make_server
from .edition import Editions
from .radio import Radio
from .speaker import Mpv, Speaker


def secret(name: str) -> str:
    return Path(os.environ.get("SECRETS", "/run/secrets"), name).read_text().strip()


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    try:
        editions = Editions(secret("suzette_url"), secret("suzette_jeton"), Path(os.environ.get("CACHE", "/cache")))
        token = secret("lecteur_jeton")
        speaker = Speaker(os.environ["ENCEINTE"])
    except (OSError, KeyError) as error:
        sys.exit(f"Réglage manquant : {error}")
    radio = Radio(editions, speaker, Mpv(Path("/tmp/mpv.sock")))
    server = make_server(("0.0.0.0", int(os.environ.get("PORT", "8100"))), token, radio, editions)
    done = threading.Event()

    def watch():
        while not done.wait(2):
            radio.watch()

    def leave(*_):
        done.set()
        threading.Thread(target=server.shutdown).start()
    signal.signal(signal.SIGTERM, leave)
    signal.signal(signal.SIGINT, leave)
    threading.Thread(target=watch, daemon=True).start()
    logging.info("lecteur prêt")
    server.serve_forever()
    radio.stop()


if __name__ == "__main__":
    main()
