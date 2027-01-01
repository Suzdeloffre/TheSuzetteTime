"""The small web interface used by Satanael and by the phone, reachable through Tailscale only."""
from __future__ import annotations

import hmac
import json
import logging
import mimetypes
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from .edition import EditionError, Editions
from .radio import Radio, SpeakerOff

log = logging.getLogger("lecteur")
_FILE = re.compile(r"^/v1/emission/(\d{4}-\d{2}-\d{2})/(\d{1,2})$")


def make_server(address: tuple[str, int], token: str, radio: Radio, editions: Editions) -> ThreadingHTTPServer:
    if len(token) < 32:
        raise ValueError("jeton du lecteur absent ou trop court")

    class Handler(BaseHTTPRequestHandler):
        server_version, sys_version = "SuzetteEnceinte", ""
        timeout = 20

        def log_message(self, *args) -> None:
            pass

        def _send(self, status: int, body: bytes, kind: str = "application/json") -> None:
            self.send_response(status)
            self.send_header("Content-Type", kind)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)

        def _json(self, status: int, value) -> None:
            self._send(status, json.dumps(value, ensure_ascii=False).encode())

        def _allowed(self) -> bool:
            given = self.headers.get("Authorization", "")
            if hmac.compare_digest(given.encode(), f"Bearer {token}".encode()):
                return True
            self._json(401, {"erreur": "Jeton absent ou invalide"})
            return False

        def _guarded(self, action) -> None:
            try:
                action()
            except SpeakerOff:
                self._json(409, {"erreur": "enceinte_eteinte"})
            except EditionError as error:
                self._json(503, {"erreur": str(error)})
            except (BrokenPipeError, ConnectionResetError):
                pass
            except Exception:  # noqa: BLE001 - one bad request must not kill the thread silently
                log.exception("erreur inattendue")
                self._json(500, {"erreur": "Erreur du lecteur"})

        def do_GET(self) -> None:
            if self.path == "/v1/sante":
                self._json(200, {"ok": True})
            elif self._allowed():
                self._guarded(self._get)

        def _get(self) -> None:
            if self.path == "/v1/etat":
                return self._json(200, radio.state())
            if self.path == "/v1/emission":
                day, segments = editions.latest()
                return self._json(200, {"edition": day, "rubriques": [
                    {"titre": s.title, "fichier": f"/v1/emission/{day}/{n}"} for n, s in enumerate(segments)]})
            wanted = _FILE.match(self.path)
            if wanted:
                day, segments = editions.latest()
                number = int(wanted[2])
                if day == wanted[1] and number < len(segments):
                    path = editions.fetch(segments[number])
                    return self._send(200, path.read_bytes(), mimetypes.guess_type(path.name)[0] or "audio/ogg")
            self._json(404, {"erreur": "Introuvable"})

        def _start_at(self) -> tuple[str | None, float]:
            """Optional body of "lecture": {"rubrique": title, "secondes": number}."""
            size = int(self.headers.get("Content-Length") or 0)
            if not 0 <= size <= 4096:
                raise ValueError
            body = json.loads(self.rfile.read(size)) if size else {}
            title, seconds = body.get("rubrique"), body.get("secondes", 0)
            if not (title is None or isinstance(title, str)) or type(seconds) not in (int, float):
                raise ValueError
            if not 0 <= seconds <= 7200:
                raise ValueError
            return title, seconds

        def do_POST(self) -> None:
            if not self._allowed():
                return
            if self.path not in ("/v1/lecture", "/v1/pause", "/v1/arret", "/v1/touche", "/v1/touche/double"):
                return self._json(404, {"erreur": "Introuvable"})
            try:
                at = self._start_at()
            except (ValueError, AttributeError, RecursionError):
                self.close_connection = True
                return self._json(400, {"erreur": "Demande illisible"})

            def run():
                extra = {}
                if self.path == "/v1/lecture":
                    radio.play(*at)
                elif self.path == "/v1/pause":
                    radio.pause()
                elif self.path.startswith("/v1/touche"):
                    radio.button(twice=self.path.endswith("/double"))
                else:
                    extra = {"reprise": radio.leave()}
                self._json(200, radio.state() | extra)
            self._guarded(run)

    return ThreadingHTTPServer(address, Handler)
