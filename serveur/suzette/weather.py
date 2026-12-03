"""Weather from Open-Meteo (no key)."""
from __future__ import annotations

import json
from datetime import date
from typing import Callable

import requests

from .config import Settings

WMO_FR = {
    0: "Ciel dégagé", 1: "Ciel plutôt dégagé", 2: "Ciel partiellement nuageux", 3: "Ciel couvert",
    45: "Brouillard", 48: "Brouillard givrant",
    51: "Bruine légère", 53: "Bruine", 55: "Bruine forte", 56: "Bruine verglaçante", 57: "Bruine verglaçante forte",
    61: "Pluie faible", 63: "Pluie modérée", 65: "Pluie forte", 66: "Pluie verglaçante", 67: "Pluie verglaçante forte",
    71: "Neige faible", 73: "Neige modérée", 75: "Neige forte", 77: "Grains de neige",
    80: "Averses faibles", 81: "Averses modérées", 82: "Averses violentes",
    85: "Averses de neige", 86: "Fortes averses de neige",
    95: "Orage", 96: "Orage avec grêle", 99: "Orage violent avec grêle",
}

JsonFetcher = Callable[[str, dict, float], dict]


def http_json(url: str, params: dict, timeout: float) -> dict:
    resp = requests.get(url, params=params, timeout=timeout)
    resp.raise_for_status()
    return resp.json()


def describe(code: int) -> str:
    return WMO_FR.get(int(code), "Météo variable")


def parse_open_meteo(data: dict, place: str) -> dict:
    daily = data["daily"]
    code = int(daily["weather_code"][0])
    precip = float(daily["precipitation_sum"][0] or 0.0)
    summary = describe(code)
    if precip >= 0.5 and code < 51:
        summary += f", {precip:.1f} mm de pluie attendus"
    return {"place": place, "summary_fr": summary, "t_min": float(daily["temperature_2m_min"][0]),
            "t_max": float(daily["temperature_2m_max"][0]), "precip_mm": precip, "weather_code": code}


def fetch_weather(day: date, settings: Settings, fetch: JsonFetcher = http_json) -> dict:
    w = settings.weather
    params = {"latitude": w["latitude"], "longitude": w["longitude"], "timezone": w.get("timezone", "Europe/Paris"),
              "daily": "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum",
              "start_date": day.isoformat(), "end_date": day.isoformat()}
    return parse_open_meteo(fetch("https://api.open-meteo.com/v1/forecast", params, settings.fetch_timeout_s),
                            w["place"])
