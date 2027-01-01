"""The radio itself: start, pause, resume, stop. Never plays without the speaker."""
from __future__ import annotations

import logging
import threading
import time
from datetime import date

from .edition import EditionError, Editions, Segment

log = logging.getLogger("lecteur")

PLAYING, PAUSED, STOPPED = "lecture", "pause", "arret"
BUTTON_RESUME = 30 * 60   # seconds: later, the key was certainly pressed for something else


class SpeakerOff(Exception):
    pass


class Radio:
    def __init__(self, editions: Editions, speaker, mpv, today=date.today, clock=time.monotonic):
        self._editions, self._speaker, self._mpv, self._today = editions, speaker, mpv, today
        self._clock, self._paused_at = clock, 0.0
        self._lock = threading.RLock()
        self._state = STOPPED
        self._day = ""
        self._queue: list[Segment] = []
        self._run = 0            # grows at each start or stop: an old loader sees it is out of date
        self._loading = False

    def play(self, title: str | None = None, seconds: float = 0) -> None:
        """Start the broadcast of the day, or go on where it was paused, unless a newer edition came out
        meanwhile. With the title of a section, start there: the radio was being heard on another device."""
        sink = self._speaker.sink()
        if sink is None:
            raise SpeakerOff
        if title is None:
            self._drop_outdated()
        with self._lock:
            self._refresh()
            if title is not None:
                self.stop()
            if self._state == PLAYING:
                return
            if self._state == PAUSED:
                # The sound server moved the stream elsewhere when the speaker left: open it again on the speaker.
                self._mpv.ask("set_property", "audio-device", f"pulse/{sink}")
                self._mpv.ask("ao-reload")
                self._mpv.ask("set_property", "pause", False)
                self._state = PLAYING
                log.info("reprise de l'édition du %s", self._day)
                return
            self._run += 1
            run = self._run
        day, segments = self._editions.latest()
        at = next((n for n, s in enumerate(segments) if s.title == title), None)
        if at is None:
            seconds = 0          # unknown section: from the beginning
        segments = segments[at or 0:]
        first = self._editions.fetch(segments[0])
        with self._lock:
            if run != self._run:
                return           # stopped, or started again, meanwhile
            self._mpv.start(sink)
            if not self._mpv.alive:
                raise EditionError("Le lecteur n'a pas démarré")
            self._mpv.ask("loadfile", str(first), "append-play", -1, {"start": f"{seconds:.1f}"})
            self._day, self._queue, self._state = day, [segments[0]], PLAYING
            self._loading = len(segments) > 1
            log.info("lecture de l'édition du %s", day)
        if self._loading:
            threading.Thread(target=self._load_rest, args=(run, segments[1:]), daemon=True).start()

    def _drop_outdated(self) -> None:
        """A radio left paused yesterday must not come back once today's edition is out."""
        with self._lock:
            run, day = self._run, self._day
            if self._state != PAUSED or day >= self._today().isoformat():
                return
        try:
            latest, _ = self._editions.latest()   # network: outside the lock
        except EditionError:
            return                                # better the old one than nothing
        with self._lock:
            if latest > day and run == self._run and self._state == PAUSED:
                log.info("édition du %s abandonnée : celle du %s est parue", day, latest)
                self.stop()

    def _load_rest(self, run: int, segments: list[Segment]) -> None:
        for segment in segments:
            try:
                path = self._editions.fetch(segment)
            except EditionError as error:
                log.warning("rubrique sautée : %s", error)
                continue
            with self._lock:
                if run != self._run:
                    return
                self._mpv.ask("loadfile", str(path), "append-play")
                self._queue.append(segment)
        with self._lock:
            if run == self._run:
                self._loading = False

    def pause(self) -> None:
        with self._lock:
            self._refresh()
            if self._state == PLAYING:
                self._mpv.ask("set_property", "pause", True)
                self._state, self._paused_at = PAUSED, self._clock()
                log.info("pause")

    def stop(self) -> None:
        with self._lock:
            if self._state != STOPPED:
                log.info("arrêt")
            self._run += 1
            self._mpv.stop()
            self._state, self._queue, self._loading = STOPPED, [], False

    def button(self, twice: bool = False) -> None:
        """The play/pause key of the speaker: once pauses or resumes, twice stops. It never starts a radio, and never
        resumes one under the alarm of Gargouille, which the same key stops."""
        with self._lock:
            self._refresh()
            state, since = self._state, self._clock() - self._paused_at
        if state == STOPPED:
            return
        if twice:
            self.stop()
        elif state == PLAYING:
            self.pause()
        elif since < BUTTON_RESUME and not self._speaker.busy():
            self.play()

    def _refresh(self) -> None:
        """Notice the end of the broadcast."""
        if self._state == STOPPED:
            return
        if not self._mpv.alive or (self._mpv.ask("get_property", "idle-active") is True and not self._loading):
            self.stop()

    def watch(self) -> None:
        """Called every few seconds: a speaker switched off pauses the radio, like headphones pulled out."""
        with self._lock:
            self._refresh()
            playing = self._state == PLAYING
        if playing and self._speaker.sink() is None:
            self.pause()

    def state(self) -> dict:
        connected = self._speaker.sink() is not None
        with self._lock:
            self._refresh()
            at = self._mpv.ask("get_property", "playlist-pos") if self._state != STOPPED else None
            title = self._queue[at].title if isinstance(at, int) and 0 <= at < len(self._queue) else ""
            time = self._mpv.ask("get_property", "time-pos") if title else None
            return {"etat": self._state, "rubrique": title, "edition": self._day, "enceinte": connected,
                    "secondes": round(time, 1) if isinstance(time, (int, float)) else 0}

    def leave(self) -> dict | None:
        """Stop, and tell where it was, so that another device can go on."""
        with self._lock:
            before = self.state()
            self.stop()
        return {k: before[k] for k in ("rubrique", "secondes")} if before["rubrique"] else None
