import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from hote import touches
from lecteur.radio import Radio
from lecteur.speaker import Speaker
from tests.test_lecteur import ApiTest as _Api, Base


def event(code, value=1, kind=1):
    return touches.EVENT.pack(0, 0, kind, code, value)


class KeysTest(unittest.TestCase):
    def setUp(self):
        self.now, self.sent = 100.0, []
        self.keys = touches.Keys(self.sent.append, lambda: self.now)

    def test_A341_once_then_twice(self):
        self.keys.key(201)
        self.assertEqual(self.sent, [False])       # at once
        self.now += 0.5
        self.keys.key(200)
        self.assertEqual(self.sent, [False, True])
        self.now += 0.5
        self.keys.key(201)                         # a third one starts again
        self.now += 3
        self.keys.key(200)
        self.assertEqual(self.sent, [False, True, False, False])

    def test_A341_the_speaker_says_next_for_two_presses(self):
        for code in (163, 165, 166):
            self.keys.key(code)
        self.assertEqual(self.sent, [True])

    def test_A341_reads_the_device_until_the_speaker_leaves(self):
        with tempfile.TemporaryDirectory() as folder:
            fifo = Path(folder) / "event5"
            os.mkfifo(fifo)
            listener = touches.Listener(self.keys, lambda: [fifo])
            listener.rescan()
            writer = os.open(fifo, os.O_WRONLY)
            os.write(writer, event(201) + event(0, 0, 0) + event(201, 0) + event(163))
            listener.step(1)
            os.close(writer)
            listener.step(1)
            self.assertEqual((self.sent, listener._open), ([False, True], {}))


class ButtonTest(Base):
    def setUp(self):
        super().setUp()
        self.now = 0.0
        self.radio = Radio(self.editions, self.speaker, self.mpv, lambda: self.today, lambda: self.now)

    def state(self):
        return self.radio.state()["etat"]

    def test_A342_pause_resume_stop(self):
        self.radio.button()
        self.assertEqual(self.state(), "arret")    # the key never starts the radio
        self.radio.play()
        seen = []
        for twice in (False, False, False, True, False):
            self.radio.button(twice)
            seen.append(self.state())
        self.assertEqual(seen, ["pause", "lecture", "pause", "arret", "arret"])

    def test_A343_not_under_the_alarm_nor_long_after(self):
        self.radio.play()
        self.radio.button()
        self.speaker.busy = lambda: True
        self.radio.button()
        self.assertEqual(self.state(), "pause")
        self.speaker.busy = lambda: False
        self.now = 31 * 60
        self.radio.button()
        self.assertEqual(self.state(), "pause")
        self.radio.play()                          # asked from a device: always
        self.assertEqual(self.state(), "lecture")


class BusyTest(unittest.TestCase):
    def busy(self, *names):
        out = "".join(f'Sink Input #{i}\n\tCorked: no\n\t\tapplication.name = "{n}"\n' for i, n in enumerate(names))
        with mock.patch("lecteur.speaker.subprocess.run", return_value=mock.Mock(stdout=out)):
            return Speaker("AA:BB:CC:DD:EE:FF").busy()

    def test_A345_the_inaudible_sound_of_the_night_is_not_the_alarm(self):
        self.assertFalse(self.busy("Gargouille veille", "The Suzette Time"))
        self.assertTrue(self.busy("Gargouille veille", "Gargouille"))


class ButtonApiTest(_Api):
    def test_A342_routes(self):
        for path in ("/v1/touche", "/v1/touche/double"):
            self.assertEqual(self.ask("POST", path, None)[0], 401)
        self.radio.play()
        for path, state in (("/v1/touche", "pause"), ("/v1/touche", "lecture"), ("/v1/touche/double", "arret")):
            status, body = self.ask("POST", path)
            self.assertEqual((status, json.loads(body)["etat"]), (200, state))


del _Api, Base   # only the cases above


if __name__ == "__main__":
    unittest.main()
