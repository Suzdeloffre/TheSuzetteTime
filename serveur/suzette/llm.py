"""Gemini access (google-genai). At most ``max_calls`` calls per edition; the key stays in the environment."""
from __future__ import annotations

import json
import os
import re
import time
from typing import Protocol


class LLMError(Exception):
    """Any problem with the AI call (no key, quota, network, invalid answer)."""


class LLM(Protocol):
    calls: int

    @property
    def available(self) -> bool: ...

    def ask_json(self, prompt: str) -> dict: ...


def parse_json_answer(text: str) -> dict:
    text = text.strip()
    text = re.sub(r"^```(?:json)?\s*|\s*```$", "", text)
    start = text.find("{")
    if start < 0:
        raise LLMError("Réponse IA illisible : aucun objet JSON")
    try:
        # raw_decode keeps the first complete object and ignores trailing text
        # (Gemini sometimes appends a second object or a comment after the JSON).
        data, _ = json.JSONDecoder().raw_decode(text[start:])
    except ValueError as exc:
        raise LLMError(f"Réponse IA illisible : {exc}") from exc
    if not isinstance(data, dict):
        raise LLMError("Réponse IA inattendue (objet JSON attendu)")
    return data


class GeminiLLM:
    def __init__(self, model: str, max_calls: int = 3, api_key: str | None = None,
                 fallback_model: str | None = None):
        self.model = model
        self.fallback_model = fallback_model or model
        self.max_calls = max_calls
        self.calls = 0  # successful calls only (the free-tier budget)
        self.attempts = 0  # every request sent, capped at four times the budget
        self.retry_delay_s = 10.0  # waits of 10 s, 30 s, 90 s between attempts
        self._key = api_key if api_key is not None else os.environ.get("GEMINI_API_KEY", "")

    @property
    def available(self) -> bool:
        return bool(self._key) and self.calls < self.max_calls

    def _generate(self, prompt: str, model: str | None = None) -> str:
        from google import genai
        from google.genai import types
        client = genai.Client(api_key=self._key, http_options=types.HttpOptions(timeout=90_000, api_version="v1beta"))
        resp = client.models.generate_content(
            model=model or self.model, contents=prompt,
            config=types.GenerateContentConfig(response_mime_type="application/json", temperature=0.7))
        return resp.text or ""

    def ask_json(self, prompt: str) -> dict:
        if not self._key:
            raise LLMError("Clé GEMINI_API_KEY absente : script modèle sans IA")
        if self.calls >= self.max_calls:
            raise LLMError("Limite d'appels IA atteinte pour cette édition")
        text = ""
        # Overloaded models (503/429) are common at night: retry patiently, alternating main and light model.
        plan = [(self.model, 0.0), (self.fallback_model, 1.0), (self.model, 3.0), (self.fallback_model, 9.0)]
        for attempt, (model, wait_factor) in enumerate(plan, 1):
            if wait_factor:
                time.sleep(self.retry_delay_s * wait_factor)
            self.attempts += 1
            try:
                text = self._generate(prompt, model)
                self.calls += 1
                break
            except Exception as exc:  # noqa: BLE001
                transient = any(code in str(exc) for code in ("503", "429", "504", "UNAVAILABLE", "DEADLINE_EXCEEDED"))
                if transient and attempt < len(plan) and self.attempts < 4 * self.max_calls:
                    continue
                raise LLMError(f"Appel Gemini en échec ({type(exc).__name__}: {str(exc)[:120]})") from exc
        return parse_json_answer(text)


class NoLLM:
    """Used when no key is configured."""
    calls = 0
    available = False

    def ask_json(self, prompt: str) -> dict:
        raise LLMError("Clé GEMINI_API_KEY absente : script modèle sans IA")
