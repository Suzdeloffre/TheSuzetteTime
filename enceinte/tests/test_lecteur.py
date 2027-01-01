import json
import tempfile
import threading
import time
import unittest
from datetime import date
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from lecteur.api import make_server
from lecteur.edition import EditionError, Editions
from lecteur.radio import Radio, SpeakerOff

TOKEN, SUZETTE = "x" * 40, "jeton-suzette"


def edition(day="2026-12-31", audios=("audio/a.ogg", "audio/b.ogg", "")):
    return {"date": day, "radio": {"segments": [
        {"id": f"s{n}", "title": f"Rubrique {n}", "audio": audio} for n, audio in enumerate(audios)]}}


class FakeSuzette:
    def __init__(self):
        outer = self
        self.edition, self.asked, self.redirect, self.refused = edition(), [], None, set()

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args): pass

            def do_GET(self):
                outer.asked.append((self.path, self.headers.get("Authorization")))
                if outer.redirect:
                    self.send_response(302)
                    self.send_header("Location", outer.redirect)
                    return self.end_headers()
                body = (json.dumps(outer.edition).encode() if self.path.endswith("latest")
                        else b"son " + self.path.encode())
                self.send_response(404 if self.path in outer.refused else 200)
                self.end_headers()
                self.wfile.write(body)
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.url = f"http://127.0.0.1:{self.server.server_port}"

    def close(self):
        self.server.shutdown()
        self.server.server_close()


class FakeSpeaker:
    on = True

    def sink(self):
        return "bluez_output.X.1" if self.on else None

    def busy(self):
        return False


class FakeMpv:
    def __init__(self):
        self.alive, self.files, self.props, self.reloads = False, [], {}, 0

    def start(self, sink):
        self.alive, self.files, self.props = True, [], {"idle-active": False, "playlist-pos": 0, "sink": sink}

    def stop(self):
        self.alive = False

    def ask(self, verb, name=None, value=None, index=None, options=None):
        if not self.alive:
            return None
        if verb == "loadfile":
            self.files.append(Path(name).name)
            if options:
                self.start_at = options["start"]
        elif verb == "ao-reload":
            self.reloads += 1
        elif verb == "set_property":
            self.props[name] = value
        else:
            return self.props.get(name)


class Base(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.cache = Path(folder.name) / "cache"
        self.suzette = FakeSuzette()
        self.addCleanup(self.suzette.close)
        self.editions = Editions(self.suzette.url, SUZETTE, self.cache, timeout=3)
        self.speaker, self.mpv = FakeSpeaker(), FakeMpv()
        self.today = date(2026, 12, 31)
        self.radio = Radio(self.editions, self.speaker, self.mpv, lambda: self.today)

    def wait(self, condition):
        for _ in range(200):
            if condition():
                return
            time.sleep(0.01)
        self.fail("attente dépassée")


class EditionTest(Base):
    def test_sections_without_a_file_of_the_edition_are_left_out(self):
        self.suzette.edition = edition(audios=("audio/a.ogg", "", "https://ailleurs.example/x.ogg", "../../secret", "/etc/x"))
        _, segments = self.editions.latest()
        self.assertEqual([s.id for s in segments], ["s0"])
        self.assertTrue(self.editions.fetch(segments[0]).is_relative_to(self.cache))

    def test_cache_is_used_when_the_server_is_away(self):
        first = self.editions.latest()
        path = self.editions.fetch(first[1][0])
        self.suzette.close()
        self.assertEqual(self.editions.latest(), first)
        self.assertEqual(self.editions.fetch(first[1][0]), path)

    def test_nothing_at_all(self):
        self.suzette.close()
        with self.assertRaises(EditionError):
            self.editions.latest()

    def test_yesterday_is_forgotten(self):
        self.editions.fetch(self.editions.latest()[1][0])
        self.suzette.edition = edition("2027-01-01")
        self.editions.latest()
        self.assertFalse((self.cache / "2026-12-31").exists())

    def test_a_strange_date_cannot_leave_the_cache(self):
        self.suzette.edition = edition("../../..")
        with self.assertRaises(EditionError):
            self.editions.latest()

    def test_the_token_never_goes_to_another_machine(self):
        other = FakeSuzette()
        self.addCleanup(other.close)
        self.suzette.redirect = other.url + "/v1/editions/latest"
        with self.assertRaises(EditionError):
            self.editions.latest()
        self.assertEqual(other.asked, [])


class RadioTest(Base):
    def test_play_pause_resume_stop(self):
        self.radio.play()
        self.wait(lambda: len(self.mpv.files) == 2)
        self.assertEqual(self.mpv.files, ["00.ogg", "01.ogg"])
        self.assertEqual(self.radio.state(), {"etat": "lecture", "rubrique": "Rubrique 0", "edition": "2026-12-31",
                                              "enceinte": True, "secondes": 0})
        self.radio.pause()
        self.assertEqual((self.radio.state()["etat"], self.mpv.props["pause"]), ("pause", True))
        self.radio.play()
        self.assertEqual((self.radio.state()["etat"], self.mpv.props["pause"]), ("lecture", False))
        self.assertEqual(len(self.mpv.files), 2)  # it went on, it did not start again
        self.radio.stop()
        self.assertEqual((self.radio.state()["etat"], self.mpv.alive), ("arret", False))

    def test_nothing_plays_without_the_speaker(self):
        self.speaker.on = False
        with self.assertRaises(SpeakerOff):
            self.radio.play()
        self.assertFalse(self.mpv.alive)

    def test_speaker_switched_off_pauses(self):
        self.radio.play()
        self.speaker.on = False
        self.radio.watch()
        self.assertEqual((self.radio.state()["etat"], self.mpv.props["pause"]), ("pause", True))

    def test_A339_paused_yesterday_gives_way_to_the_new_edition(self):
        self.radio.play()
        self.wait(lambda: not self.radio._loading)
        self.radio.pause()
        self.today, self.suzette.edition = date(2027, 1, 1), edition("2027-01-01")
        self.radio.play()
        self.wait(lambda: not self.radio._loading)
        state = self.radio.state()
        self.assertEqual((state["etat"], state["edition"]), ("lecture", "2027-01-01"))
        self.assertNotIn("pause", self.mpv.props)  # a new player, started from the beginning

    def test_A339_paused_yesterday_goes_on_without_a_newer_edition(self):
        self.radio.play()
        self.wait(lambda: not self.radio._loading)
        self.radio.pause()
        self.today = date(2027, 1, 1)
        self.radio.play()                     # past midnight, nothing new yet
        self.assertEqual((self.mpv.reloads, self.mpv.props["pause"]), (1, False))
        self.radio.pause()
        self.suzette.close()
        self.radio.play()                     # server away
        self.assertEqual((self.mpv.reloads, self.radio.state()["edition"]), (2, "2026-12-31"))

    def test_speaker_back_is_opened_again(self):
        self.radio.play()
        self.speaker.on = False
        self.radio.watch()
        self.speaker.on = True
        self.radio.play()
        self.assertEqual((self.mpv.reloads, self.mpv.props["pause"]), (1, False))

    def test_goes_on_where_another_device_was(self):
        self.suzette.edition = edition(audios=("audio/a.ogg", "audio/b.ogg", "audio/c.ogg"))
        self.radio.play("Rubrique 1", 42.25)
        self.wait(lambda: not self.radio._loading)
        self.assertEqual((self.mpv.files, self.mpv.start_at), (["01.ogg", "02.ogg"], "42.2"))
        self.mpv.props.update({"playlist-pos": 1, "time-pos": 7.04})
        self.assertEqual(self.radio.leave(), {"rubrique": "Rubrique 2", "secondes": 7.0})
        self.assertEqual((self.radio.state()["etat"], self.radio.leave()), ("arret", None))
        self.radio.play("Inconnue", 42)
        self.assertEqual((self.mpv.files[0], self.mpv.start_at), ("00.ogg", "0.0"))

    def test_end_of_the_broadcast(self):
        self.radio.play()
        self.wait(lambda: not self.radio._loading)
        self.mpv.props["idle-active"] = True
        self.assertEqual(self.radio.state()["etat"], "arret")

    def test_a_missing_section_is_skipped(self):
        self.suzette.edition = edition(audios=("audio/a.ogg", "audio/b.ogg", "audio/c.ogg"))
        self.suzette.refused = {"/v1/editions/2026-12-31/fichiers/audio/b.ogg"}
        self.radio.play()
        self.wait(lambda: not self.radio._loading)
        self.assertEqual(self.mpv.files, ["00.ogg", "02.ogg"])
        self.mpv.props["playlist-pos"] = 1
        self.assertEqual(self.radio.state()["rubrique"], "Rubrique 2")


class ApiTest(Base):
    def setUp(self):
        super().setUp()
        self.api = make_server(("127.0.0.1", 0), TOKEN, self.radio, self.editions)
        threading.Thread(target=self.api.serve_forever, daemon=True).start()
        self.addCleanup(self.api.server_close)
        self.addCleanup(self.api.shutdown)

    def ask(self, method, path, token=TOKEN, data=None):
        request = urllib.request.Request(f"http://127.0.0.1:{self.api.server_port}{path}", method=method, data=data)
        if token:
            request.add_header("Authorization", f"Bearer {token}")
        try:
            with urllib.request.urlopen(request, timeout=5) as answer:
                return answer.status, answer.read()
        except urllib.error.HTTPError as error:
            with error:
                return error.code, error.read()

    def test_everything_needs_the_token(self):
        for method, path in (("GET", "/v1/etat"), ("GET", "/v1/emission"), ("GET", "/v1/emission/2026-12-31/0"),
                             ("POST", "/v1/lecture"), ("POST", "/v1/pause"), ("POST", "/v1/arret")):
            for token in (None, "faux", TOKEN + "x"):
                self.assertEqual(self.ask(method, path, token)[0], 401, path)
        self.assertEqual(self.ask("GET", "/v1/sante", None)[0], 200)
        self.assertFalse(self.mpv.alive)

    def test_a_short_token_is_refused_at_start(self):
        with self.assertRaises(ValueError):
            make_server(("127.0.0.1", 0), "court", self.radio, self.editions)

    def test_commands(self):
        for path, state in (("/v1/lecture", "lecture"), ("/v1/pause", "pause"), ("/v1/arret", "arret")):
            status, body = self.ask("POST", path)
            self.assertEqual((status, json.loads(body)["etat"]), (200, state))
        self.assertEqual(self.ask("GET", "/v1/lecture")[0], 404)

    def test_start_somewhere_and_stop_with_the_place(self):
        body = json.dumps({"rubrique": "Rubrique 1", "secondes": 12}).encode()
        self.assertEqual(self.ask("POST", "/v1/lecture", data=body)[0], 200)
        self.mpv.props["time-pos"] = 13.5
        self.assertEqual(json.loads(self.ask("POST", "/v1/arret")[1])["reprise"],
                         {"rubrique": "Rubrique 1", "secondes": 13.5})
        for wrong in (b"{", b"[]", b'{"secondes": -1}', b'{"secondes": true}', b'{"secondes": NaN}',
                      b'{"rubrique": 3}', b"x" * 5000):
            self.assertEqual(self.ask("POST", "/v1/lecture", data=wrong)[0], 400, wrong[:20])
        self.assertFalse(self.mpv.alive)

    def test_speaker_off(self):
        self.speaker.on = False
        status, body = self.ask("POST", "/v1/lecture")
        self.assertEqual((status, json.loads(body)), (409, {"erreur": "enceinte_eteinte"}))

    def test_suzette_away(self):
        self.suzette.close()
        self.assertEqual(self.ask("POST", "/v1/lecture")[0], 503)

    def test_files_for_listening_on_the_computer(self):
        status, body = self.ask("GET", "/v1/emission")
        first = json.loads(body)["rubriques"][0]
        self.assertEqual((status, first["titre"]), (200, "Rubrique 0"))
        self.assertTrue(self.ask("GET", first["fichier"])[1].startswith(b"son "))
        for path in ("/v1/emission/2026-12-31/9", "/v1/emission/2020-01-01/0", "/v1/emission/../x"):
            self.assertEqual(self.ask("GET", path)[0], 404)


if __name__ == "__main__":
    unittest.main()
