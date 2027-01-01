"""The Bluetooth speaker and mpv, which plays on it and on nothing else."""
from __future__ import annotations

import json
import os
import re
import socket
import subprocess
import threading
import time
from pathlib import Path

CLIENT = "The Suzette Time"   # Gargouille recognises the radio by this name
KEEP_AWAKE = "Gargouille veille"   # inaudible sound of Gargouille at night: the speaker is not busy


class Speaker:
    """Finds the speaker among the outputs of the sound server, by its Bluetooth address."""

    def __init__(self, address: str):
        self._mark = "bluez_output." + address.upper().replace(":", "_")

    def sink(self) -> str | None:
        try:
            out = subprocess.run(["pactl", "list", "short", "sinks"], capture_output=True, text=True, timeout=5)
        except (OSError, subprocess.TimeoutExpired):
            return None
        for line in out.stdout.splitlines():
            fields = line.split("\t")
            if len(fields) > 1 and fields[1].startswith(self._mark):
                return fields[1]
        return None

    def busy(self) -> bool:
        """True while another program sends sound to the speaker (the alarm of Gargouille)."""
        try:
            out = subprocess.run(["pactl", "list", "sink-inputs"], capture_output=True, text=True, timeout=5,
                                 env={**os.environ, "LC_ALL": "C.UTF-8"})
        except (OSError, subprocess.TimeoutExpired):
            return False
        ours = [f'application.name = "{name}"' for name in (CLIENT, KEEP_AWAKE)]
        return any("Corked: no" in block and not any(name in block for name in ours)
                   for block in re.split(r"^Sink Input #", out.stdout, flags=re.MULTILINE)[1:])


class Mpv:
    """One mpv process, driven through its JSON socket."""

    def __init__(self, sock: Path, command: str = "mpv"):
        self._path, self._command = sock, command
        self._process: subprocess.Popen | None = None
        self._lock = threading.Lock()

    def start(self, sink: str) -> None:
        self.stop()
        self._path.unlink(missing_ok=True)
        self._process = subprocess.Popen(
            [self._command, "--no-config", "--idle=yes", "--no-video", "--no-terminal", "--ytdl=no",
             "--load-scripts=no", "--ao=pulse", f"--audio-device=pulse/{sink}", f"--audio-client-name={CLIENT}",
             f"--input-ipc-server={self._path}"], stdin=subprocess.DEVNULL)
        for _ in range(100):
            if self._path.exists() or self._process.poll() is not None:
                break
            time.sleep(0.05)

    def stop(self) -> None:
        process, self._process = self._process, None
        if process and process.poll() is None:
            process.terminate()
            try:
                process.wait(3)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()

    @property
    def alive(self) -> bool:
        return self._process is not None and self._process.poll() is None

    def ask(self, *command):
        """Send one command and return its data; None when mpv is away or refuses."""
        if not self.alive:
            return None
        with self._lock:
            try:
                with socket.socket(socket.AF_UNIX) as link:
                    link.settimeout(3)
                    link.connect(str(self._path))
                    link.sendall(json.dumps({"command": command, "request_id": 7}).encode() + b"\n")
                    for line in link.makefile("rb"):
                        answer = json.loads(line)
                        if answer.get("request_id") == 7 and "error" in answer:  # the rest are events
                            return answer.get("data") if answer["error"] == "success" else None
            except (OSError, ValueError):
                pass
        return None
