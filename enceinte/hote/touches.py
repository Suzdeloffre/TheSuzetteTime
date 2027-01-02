#!/usr/bin/env python3
"""Host program (outside Docker, standard library only): the play/pause key of the speaker drives the radio.

One press pauses or resumes, two presses stop. Reads the AVRCP input devices (/dev/input/eventN), which several
programs can read at once: Gargouille has its own listener, for its alarm.
"""
from __future__ import annotations

import logging
import os
import select
import struct
import time
import urllib.request
from pathlib import Path

log = logging.getLogger("touches")
EVENT = struct.Struct("llHHi")   # struct input_event: timeval, type, code, value
EV_KEY = 1
RESCAN = 10      # seconds between two searches of the speaker; its keys are read at once
# KEY_PAUSE, KEY_PLAYPAUSE, KEY_PLAYCD, KEY_PAUSECD, KEY_PLAY
TOGGLE = {119, 164, 200, 201, 207}
# The speaker itself turns two quick presses into "next track": KEY_NEXTSONG
NEXT = 163
TWICE = 1.0       # seconds between two presses sent one by one


def presses(data: bytes) -> list[int]:
    """Codes of the keys pressed (not released) in the bytes read from a device."""
    usable = len(data) - len(data) % EVENT.size
    return [code for _, _, kind, code, value in EVENT.iter_unpack(data[:usable]) if kind == EV_KEY and value == 1]


def devices(sys_input: Path = Path("/sys/class/input"), dev: Path = Path("/dev/input")) -> list[Path]:
    """Event devices whose name contains "(AVRCP)"."""
    found = []
    for entry in sorted(sys_input.glob("event*")):
        try:
            if "(AVRCP)" in (entry / "device" / "name").read_text(errors="replace"):
                found.append(dev / entry.name)
        except OSError:
            pass
    return found


class Player:
    def __init__(self, url: str, token: str):
        self._url, self._token = url.rstrip("/"), token

    def press(self, twice: bool) -> None:
        request = urllib.request.Request(self._url + ("/v1/touche/double" if twice else "/v1/touche"), method="POST",
                                         data=b"", headers={"Authorization": f"Bearer {self._token}"})
        try:
            with urllib.request.urlopen(request, timeout=10) as answer:
                answer.read()
        except OSError as error:
            log.warning("lecteur injoignable : %s", error)


class Keys:
    """Turns key codes into "once" (at once: the pause must not wait) and "twice"."""

    def __init__(self, press, clock=time.monotonic):
        self._press, self._clock, self._last = press, clock, None

    def key(self, code: int) -> None:
        now = self._clock()
        if code == NEXT or (code in TOGGLE and self._last is not None and now - self._last < TWICE):
            self._last = None
            log.info("deux appuis (touche %d)", code)
            self._press(True)
        elif code in TOGGLE:
            log.info("un appui (touche %d)", code)
            self._press(False)
            self._last = now
        else:
            log.info("touche %d ignorée", code)


class Listener:
    def __init__(self, keys: Keys, find=devices):
        self._keys, self._find = keys, find
        self._open: dict[int, Path] = {}
        self._refused: set[Path] = set()

    def rescan(self) -> None:
        for path in self._find():
            if path in self._open.values():
                continue
            try:
                self._open[os.open(path, os.O_RDONLY | os.O_NONBLOCK)] = path
                self._refused.discard(path)
                log.info("enceinte écoutée : %s", path)
            except OSError as error:
                if path not in self._refused:
                    log.warning("lecture impossible de %s (règle udev ?) : %s", path, error)
                    self._refused.add(path)

    def step(self, timeout: float) -> None:
        if not self._open:
            time.sleep(timeout)
            return
        for fd in select.select(list(self._open), [], [], timeout)[0]:
            try:
                data = os.read(fd, EVENT.size * 64)
            except BlockingIOError:
                continue
            except OSError:
                data = b""
            if not data:   # the speaker left: rescan() finds it again
                os.close(fd)
                log.info("enceinte partie : %s", self._open.pop(fd))
            for code in presses(data):
                self._keys.key(code)


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    secret = Path(os.environ.get("JETON_FICHIER", Path.home() / "suzette-enceinte/secrets/lecteur_jeton"))
    player = Player(os.environ.get("LECTEUR_URL", "http://127.0.0.1:8100"), secret.read_text().strip())
    listener = Listener(Keys(player.press))
    scanned = 0.0
    while True:
        if time.monotonic() - scanned >= RESCAN:
            listener.rescan()
            scanned = time.monotonic()
        listener.step(RESCAN)


if __name__ == "__main__":
    main()
