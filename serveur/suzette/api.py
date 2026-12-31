"""HTTP API V1 (FastAPI): serves the editions stored by the generator. Run: uvicorn suzette.api:app"""
from __future__ import annotations

import hmac
import json
import mimetypes
import os
import re
from datetime import date as Date, timedelta
from typing import Literal

from fastapi import Depends, FastAPI, HTTPException, Response
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, Field, model_validator

from .balance import REASONS
from .storage import DATE_RE, Storage, UnsafePath, load_profile, open_storage, safe_relpath, save_profile

TOKEN_ENV = "SUZETTE_API_TOKEN"
_bearer = HTTPBearer(auto_error=False)


class Birth(BaseModel):
    date: Date
    heure: str = Field(pattern=r"^\d{1,2}:\d{2}$")
    lieu: str = ""
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    fuseau: str = "Europe/Paris"


class Weather(BaseModel):
    lieu: str
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)


class Profile(BaseModel):
    naissance: Birth | None = None
    meteo: Weather | None = None
    nombre_articles: int | None = Field(default=None, ge=1, le=12)
    # Free text written by the reader (interests, expectations, sources); guides triage and writing
    portrait: str | None = Field(default=None, max_length=4000)


class Vote(BaseModel):
    vote: Literal[1, -1, 0]  # 1 thumbs up, -1 thumbs down, 0 cancels
    date: Date
    theme: str = Field(default="", max_length=80)
    source: str = Field(default="", max_length=120)
    raison: str | None = None  # identifier of balance.REASONS
    titre: str | None = Field(default=None, max_length=200)  # title of the article

    @model_validator(mode="after")
    def check_reason(self) -> Vote:
        if self.raison is None:
            return self
        if self.raison not in REASONS:
            raise ValueError("Raison inconnue")
        if self.vote and REASONS[self.raison][0] != self.vote:
            raise ValueError("Raison incompatible avec le vote")
        return self


FEEDBACK_PATH = "retours.json"
ARTICLE_ID_RE = re.compile(r"^[A-Za-z0-9_-]{1,64}$")


def check_token(creds: HTTPAuthorizationCredentials | None = Depends(_bearer)) -> None:
    """401 unless the Bearer token equals SUZETTE_API_TOKEN (constant-time comparison)."""
    expected = os.environ.get(TOKEN_ENV, "")
    given = creds.credentials if creds and creds.scheme.lower() == "bearer" else ""
    # No configured token means everything is refused, never everything allowed.
    if not expected or not hmac.compare_digest(given.encode(), expected.encode()):
        raise HTTPException(401, "Jeton absent ou invalide", headers={"WWW-Authenticate": "Bearer"})


def create_app(storage: Storage | None = None) -> FastAPI:
    app = FastAPI(title="The Suzette Time", docs_url=None, redoc_url=None, openapi_url=None)
    store: Storage = storage or open_storage()

    def valid_date(value: str) -> str:
        if not DATE_RE.match(value):
            raise HTTPException(404, "Date invalide")
        return value

    @app.get("/v1/sante")
    def health() -> dict:
        return {"ok": True}

    @app.get("/v1/editions/latest", dependencies=[Depends(check_token)])
    def latest() -> Response:
        dates = store.list_dates()
        raw = store.read(f"{dates[-1]}/edition.json") if dates else None
        if raw is None:
            raise HTTPException(404, "Aucune édition")
        return Response(raw, media_type="application/json")

    @app.get("/v1/horoscope/latest", dependencies=[Depends(check_token)])
    def latest_horoscope() -> Response:
        # The weekly horoscope is written by the Sunday night run, next to that day's edition: look at the latest ones.
        sundays = [d for d in store.list_dates() if Date.fromisoformat(d).weekday() == 6]
        for d in reversed(sundays[-8:]):
            raw = store.read(f"horoscope-semaine/{d}.json")
            if raw is not None:
                return Response(raw, media_type="application/json")
        raise HTTPException(404, "Aucun horoscope de la semaine")

    @app.get("/v1/editions/{day}", dependencies=[Depends(check_token)])
    def edition(day: str) -> Response:
        raw = store.read(f"{valid_date(day)}/edition.json")
        if raw is None:
            raise HTTPException(404, "Édition introuvable")
        return Response(raw, media_type="application/json")

    @app.get("/v1/editions/{day}/fichiers/{chemin:path}", dependencies=[Depends(check_token)])
    def edition_file(day: str, chemin: str) -> Response:
        try:
            raw = store.read(f"{valid_date(day)}/{safe_relpath(chemin)}")
        except UnsafePath:
            raise HTTPException(400, "Chemin refusé") from None
        if raw is None:
            raise HTTPException(404, "Fichier introuvable")
        return Response(raw, media_type=mimetypes.guess_type(chemin)[0] or "application/octet-stream")

    @app.get("/v1/rapports", dependencies=[Depends(check_token)])
    def reports(jours: int = 90) -> list[dict]:
        since = (Date.today() - timedelta(days=max(jours, 0))).isoformat()
        out = []
        for d in reversed(store.list_dates()):
            if d < since:
                continue
            raw = store.read(f"{d}/rapport.json")
            try:
                funnel = json.loads(raw).get("funnel", {}) if raw else {}
            except ValueError:
                funnel = {}
            out.append({"date": d, "entonnoir": funnel})
        return out

    @app.put("/v1/profil", dependencies=[Depends(check_token)])
    def put_profile(profile: Profile) -> dict:
        save_profile(store, profile.model_dump(mode="json", exclude_unset=True))
        return {"ok": True}

    @app.get("/v1/profil", dependencies=[Depends(check_token)])
    def get_profile() -> dict:
        return load_profile(store) or {}

    def read_feedback() -> dict:
        raw = store.read(FEEDBACK_PATH)
        try:
            data = json.loads(raw.decode("utf-8")) if raw else {}
        except ValueError:
            data = {}
        votes = data.get("votes") if isinstance(data, dict) else None
        return {"votes": votes if isinstance(votes, dict) else {}}

    @app.put("/v1/retours/{article_id}", dependencies=[Depends(check_token)])
    def put_feedback(article_id: str, body: Vote) -> dict:
        if not ARTICLE_ID_RE.match(article_id):
            raise HTTPException(404, "Article invalide")
        data = read_feedback()
        if body.vote == 0:
            data["votes"].pop(article_id, None)
        else:
            data["votes"][article_id] = {"article_id": article_id, "vote": body.vote, "date": body.date.isoformat(),
                                         "theme": body.theme, "source": body.source,
                                         **body.model_dump(include={"raison", "titre"}, exclude_none=True)}
        store.write(FEEDBACK_PATH, json.dumps(data, ensure_ascii=False, indent=1).encode("utf-8"))
        return {"ok": True}

    @app.get("/v1/retours", dependencies=[Depends(check_token)])
    def get_feedback() -> dict:
        return read_feedback()

    return app


class _LazyApp:
    """ASGI app built on first request, so importing the module needs no configuration."""

    def __init__(self) -> None:
        self._app: FastAPI | None = None

    async def __call__(self, scope, receive, send) -> None:
        if self._app is None:
            self._app = create_app()
        await self._app(scope, receive, send)


app = _LazyApp()
