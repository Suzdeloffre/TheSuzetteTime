"""Generates the short demo WAV files (tones) used as the sample radio sections. No dependency."""
import math, os, struct, wave

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "demo", "audio")


def tone(name, secs, notes, rate=16000):
    os.makedirs(OUT, exist_ok=True)
    with wave.open(os.path.join(OUT, name + ".wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate)
        frames = []
        for i in range(int(secs * rate)):
            t = i / rate
            env = min(1, t * 20, (secs - t) * 20)
            frames.append(struct.pack("<h", int(9000 * env * math.sin(2 * math.pi * notes[int(t * 4) % len(notes)] * t))))
        w.writeframes(b"".join(frames))


tone("intro", 3, [440, 554, 659]); tone("meteo", 3, [330, 392]); tone("actualites", 4, [392, 440, 494, 440])
tone("horoscope", 3, [523, 659]); tone("cloture", 2, [659, 523, 440])
