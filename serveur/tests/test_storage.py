"""A-54: local storage and fake Cloud Storage (no network)."""
import pytest
from google.api_core.exceptions import NotFound

from suzette.storage import GcsStorage, LocalStorage, UnsafePath, load_profile, open_storage, save_profile


class FakeBlob:
    def __init__(self, store, name):
        self.store, self.name = store, name

    def download_as_bytes(self):
        if self.name not in self.store:
            raise NotFound("absent")
        return self.store[self.name]

    def upload_from_string(self, data):
        self.store[self.name] = data


class FakeBucket:
    def __init__(self, store):
        self.store = store

    def blob(self, name):
        return FakeBlob(self.store, name)


class FakeListing(list):
    def __init__(self, prefixes):
        super().__init__()
        self.prefixes = set(prefixes)


class FakeClient:
    """Looks like google.cloud.storage.Client for the calls used by GcsStorage."""

    def __init__(self):
        self.store = {}

    def bucket(self, name):
        return FakeBucket(self.store)

    def list_blobs(self, bucket, prefix="", delimiter=None):
        names = [n for n in self.store if n.startswith(prefix)]
        return FakeListing({prefix + n[len(prefix):].split("/")[0] + "/" for n in names if "/" in n[len(prefix):]})


def _exercise(storage):
    assert storage.read("2026-12-03/edition.json") is None
    storage.write("2026-12-03/edition.json", b"{}")
    storage.write("2026-12-03/audio/intro.ogg", b"OggS")
    storage.write("2026-12-01/edition.json", b"{}")
    storage.write("2026-12-02/rapport.json", b"{}")  # no edition.json: ignored
    storage.write("historique.json", b"[]")
    assert storage.read("2026-12-03/audio/intro.ogg") == b"OggS"
    assert storage.list_dates() == ["2026-12-01", "2026-12-03"]
    for bad in ("../x", "a/../../x", "/etc/passwd", "a\\b", "a//b", ""):
        with pytest.raises(UnsafePath):
            storage.read(bad)
        with pytest.raises(UnsafePath):
            storage.write(bad, b"x")
    save_profile(storage, {"nombre_articles": 4})
    assert load_profile(storage) == {"nombre_articles": 4}


def test_local_storage(tmp_path):
    _exercise(LocalStorage(tmp_path))
    assert (tmp_path / "2026-12-03" / "audio" / "intro.ogg").read_bytes() == b"OggS"
    assert not (tmp_path.parent / "x").exists()


def test_fake_cloud_storage():
    client = FakeClient()
    _exercise(GcsStorage("mon-compartiment", client=client))
    assert "2026-12-03/edition.json" in client.store


def test_cloud_storage_prefix():
    client = FakeClient()
    GcsStorage("b", "sub", client=client).write("2026-12-03/edition.json", b"{}")
    assert list(client.store) == ["sub/2026-12-03/edition.json"]
    assert GcsStorage("b", "sub", client=client).list_dates() == ["2026-12-03"]


def test_open_storage_chooses_implementation(tmp_path, monkeypatch):
    assert isinstance(open_storage(str(tmp_path)), LocalStorage)
    monkeypatch.setenv("SUZETTE_STOCKAGE", str(tmp_path))
    assert open_storage().root == tmp_path
    import google.cloud.storage as gcs
    monkeypatch.setattr(gcs, "Client", FakeClient)
    g = open_storage("gs://bucket/dossier")
    assert isinstance(g, GcsStorage) and g.bucket_name == "bucket" and g.prefix == "dossier/"


def test_bad_profile_file_is_ignored(tmp_path):
    s = LocalStorage(tmp_path)
    s.write("profil.json", b"pas du json")
    assert load_profile(s) is None
