"""AI access: Gemini (google-genai) or Nemotron (NVIDIA API). The key stays in the environment.

Free-tier budget (V2): ``max_calls`` successful calls in all, ``max_flash_calls`` of them on the main (Flash) model.
Each call chooses its tier: ``"flash"`` (dossiers, radio script, weekly horoscope) or ``"lite"`` (triage, short summaries).
An overloaded Flash falls back to Flash-Lite, and a Flash call is never made once the Flash budget is spent.
"""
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

    def ask_json(self, prompt: str, step: str = "", thinking: str | None = None, tier: str = "flash") -> dict: ...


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


# Reasoning effort -> Gemini 3 ``thinking_level`` and Gemini 2.5 ``thinking_budget`` (tokens; 0 = no reasoning)
THINKING_LEVELS = {"off": "MINIMAL", "minimal": "MINIMAL", "low": "LOW", "medium": "MEDIUM", "high": "HIGH"}
THINKING_BUDGETS = {"off": 0, "minimal": 128, "low": 1024, "medium": 4096, "high": 8192}


def thinking_variants(effort: str | None, types) -> list:
    """ThinkingConfig candidates, most likely first; the last one (None) means "leave the model default"."""
    if not effort or effort not in THINKING_LEVELS:
        return [None]
    return [("level", types.ThinkingConfig(thinking_level=THINKING_LEVELS[effort])),
            ("budget", types.ThinkingConfig(thinking_budget=THINKING_BUDGETS[effort])), None]


class GeminiLLM:
    provider = "Gemini"
    key_name = "GEMINI_API_KEY"

    def __init__(self, model: str, max_calls: int = 10, api_key: str | None = None,
                 fallback_model: str | None = None, max_flash_calls: int = 6, backup: "NemotronLLM | None" = None):
        self.model = model  # main (Flash) model
        self.fallback_model = fallback_model or model  # light (Flash-Lite) model
        self.max_calls = max_calls
        self.max_flash_calls = max_flash_calls
        self.calls = 0  # successful calls only (the free-tier budget)
        self.flash_calls = 0  # successful calls made on the main model
        self.attempts = 0  # every request sent, capped at four times the budget
        self.usage: list[dict] = []  # one entry per successful call: step, model, tokens, duration
        self._thinking: str | None = None  # effort of the call in progress (read by _generate)
        self._step = ""
        self._thinking_mode = 0  # index of the thinking variant the model accepted
        self.retry_delay_s = 10.0  # waits of 10 s, 30 s, 90 s between attempts
        self._key = api_key if api_key is not None else os.environ.get("GEMINI_API_KEY", "")
        # V3: backup AI (Nemotron Ultra), tried when Gemini is overloaded, in place of the light model.
        # Its calls share this object's budget and usage list; they never count as Flash calls.
        self.backup = backup
        if backup is not None:
            backup.usage = self.usage
        self.notes: list[str] = []  # backup events for the report alerts (read and cleared by generate._ask)
        # The night job stops at 20 min: the backup gets 10 min in all, and a timeout disables it for the run.
        self.backup_budget_s = 600.0
        self.backup_spent_s = 0.0

    @property
    def lite_calls(self) -> int:
        return self.calls - self.flash_calls

    @property
    def available(self) -> bool:
        return bool(self._key) and self.calls < self.max_calls

    def _generate(self, prompt: str, model: str | None = None) -> str:
        from google import genai
        from google.genai import types
        client = genai.Client(api_key=self._key, http_options=types.HttpOptions(timeout=90_000, api_version="v1beta"))
        variants = thinking_variants(self._thinking, types)
        start = min(self._thinking_mode, len(variants) - 1)
        for n in range(start, len(variants)):
            variant = variants[n]
            kwargs = {"thinking_config": variant[1]} if variant else {}
            try:
                t0 = time.monotonic()
                resp = client.models.generate_content(
                    model=model or self.model, contents=prompt,
                    config=types.GenerateContentConfig(response_mime_type="application/json", temperature=0.7,
                                                       **kwargs))
            except Exception as exc:  # noqa: BLE001
                # A model that refuses the reasoning parameter (400) is called again with the next variant, never fails.
                if "thinking" in str(exc).lower() and n + 1 < len(variants) and not _is_transient(exc):
                    continue
                raise
            self._thinking_mode = n
            self._record_usage(resp, model or self.model, variant[0] if variant else "default",
                               time.monotonic() - t0)
            return resp.text or ""
        raise LLMError("Aucune variante de réflexion acceptée")  # unreachable: the last variant has no parameter

    def _record_usage(self, resp, model: str, thinking_mode: str, seconds: float) -> None:
        u = getattr(resp, "usage_metadata", None)

        def tokens(*names):
            for name in names:
                value = getattr(u, name, None)
                if isinstance(value, int):
                    return value
            return 0

        self.usage.append({
            "step": self._step, "model": model, "thinking": self._thinking or "default", "thinking_param": thinking_mode,
            "prompt_tokens": tokens("prompt_token_count"),
            "output_tokens": tokens("candidates_token_count", "response_token_count"),
            "thoughts_tokens": tokens("thoughts_token_count"), "total_tokens": tokens("total_token_count"),
            "duration_s": round(seconds, 1)})

    def ask_json(self, prompt: str, step: str = "", thinking: str | None = None, tier: str = "flash") -> dict:
        self._step, self._thinking = step, thinking
        if not self._key:
            raise LLMError(f"Clé {self.key_name} absente : script modèle sans IA")
        if self.calls >= self.max_calls:
            raise LLMError("Limite d'appels IA atteinte pour aujourd'hui")
        # (engine, model, wait factor, is it a Flash call). Overloaded models (503/429) are common at night: retry
        # patiently; a Flash request alternates with a fallback, but never exceeds the Flash budget.
        # V3: the fallback is the backup AI (Nemotron Ultra) when there is one, otherwise Gemini's light model.
        lite = (self, self.fallback_model)
        backup = None
        if self.backup is not None and self.backup._key and self.backup_spent_s < self.backup_budget_s:
            # Ultra for every task: Lightning, faster, lost 6 long versions out of 10 in the 10 December trial.
            backup = (self.backup, self.backup.model)
        if tier == "lite":
            steps = [lite, backup or lite, lite, backup or lite]
        elif self.flash_calls < self.max_flash_calls:
            steps = [(self, self.model), backup or lite, (self, self.model), backup or lite]
        else:  # Flash budget spent: a "flash" request goes to the backup first, the better writer of the two
            steps = [backup or lite, lite, backup or lite, lite]
        plan = [(engine, model, wait, engine is self and model == self.model and tier != "lite")
                for (engine, model), wait in zip(steps, (0.0, 1.0, 3.0, 9.0))]
        if backup is not None and tier != "lite":
            plan.append((self, self.fallback_model, 9.0, False))  # last resort: Gemini's light model
        text = ""
        gemini_down: Exception | None = None  # hard Gemini error (402 quota, refused key): only the backup is left
        last_error: Exception | None = None
        for attempt, (engine, model, wait_factor, is_flash) in enumerate(plan, 1):
            if engine is not self and (not engine._key or self.backup_spent_s >= self.backup_budget_s):
                continue  # backup disabled during this run (retired model, refused key, timeout, time spent)
            if engine is self and gemini_down is not None:
                continue
            if wait_factor:
                time.sleep(self.retry_delay_s * wait_factor)
            self.attempts += 1
            try:
                if engine is self:
                    text = self._generate(prompt, model)
                else:
                    # Without reasoning: the journal took 71 s instead of 146 s, and with reasoning it failed twice out of three
                    # nights on the free NVIDIA API (10 December trial); the night job must end within 20 min.
                    engine._step, engine._thinking = step, "off"
                    t0 = time.monotonic()
                    try:
                        text = engine._generate(prompt, model)
                    finally:
                        self.backup_spent_s += time.monotonic() - t0
                    parse_json_answer(text)  # an unreadable backup answer moves on to the next attempt
                    self.notes.append(f"{step or 'appel IA'} : Gemini indisponible, rédigé par {model} (secours)")
                self.calls += 1
                self.flash_calls += 1 if is_flash else 0
                break
            except Exception as exc:  # noqa: BLE001
                last_error = exc
                if engine is not self:
                    # The backup never stops the plan: any failure moves on to Gemini. A retired model (410), an
                    # unknown one (404) or a refused key (401/403) disables it for the rest of the run.
                    msg = str(exc)
                    self.notes.append(f"Secours {model} en échec ({msg[:100]})")
                    if any(f"HTTP {code}" in msg for code in (401, 403, 404, 410)) or "Timeout" in f"{type(exc).__name__}{msg}":
                        engine._key = ""
                    if attempt < len(plan) and self.attempts < 4 * self.max_calls:
                        continue
                transient = _is_transient(exc)
                if transient and attempt < len(plan) and self.attempts < 4 * self.max_calls:
                    continue
                if engine is self and any(e is not self and e._key for e, *_ in plan[attempt:]):
                    gemini_down = exc  # e.g. 402 RESOURCE_EXHAUSTED (2 December): try the backup before giving up
                    continue
                raise LLMError(f"Appel {self.provider} en échec ({type(exc).__name__}: {str(exc)[:120]})") from exc
        else:
            exc = gemini_down or last_error
            raise LLMError(f"Appel {self.provider} en échec ({type(exc).__name__}: {str(exc)[:120]})") from exc
        return parse_json_answer(text)


# Reasoning effort -> Nemotron 3 chat template switches (NVIDIA hosted API, OpenAI-compatible)
NEMOTRON_THINKING = {"off": {"enable_thinking": False}, "minimal": {"enable_thinking": False},
                     "low": {"enable_thinking": True, "low_effort": True}, "medium": {"enable_thinking": True},
                     "high": {"enable_thinking": True}}
NVIDIA_API_URL = "https://integrate.api.nvidia.com/v1/chat/completions"
# Rules Nemotron broke in the 10 December trial (docs/rapports/2026-12-10-essai-nemotron.md); Gemini follows them already.
NEMOTRON_SYSTEM = ("Réponds uniquement par un objet JSON valide. Respecte strictement les consignes du message, "
                   "en particulier : une année s'écrit toujours en chiffres (2026, jamais « deux mille vingt-six ») ; "
                   "emploie le nom français quand il existe et traduis les termes anglais (« superbulles », "
                   "« l'onde de Radcliffe ») ; ne change aucune date ni aucun chiffre des données : en cas de doute, "
                   "omets-le ; quand une information importante manque (qui décide, combien, l'avis des intéressés…), "
                   "dis-le une fois, brièvement et naturellement, sans formule technique sur « les données ».")
_THINK_RE = re.compile(r"<think>.*?</think>", re.S)


def assemble_stream(lines, deadline: float | None = None) -> dict:
    """Server-sent events of an OpenAI-compatible stream -> the shape of a non-streamed answer."""
    content, reasoning, usage = [], [], {}
    for line in lines:
        if deadline is not None and time.monotonic() > deadline:
            raise LLMError("Timeout : réponse trop longue, abandonnée")
        if isinstance(line, bytes):
            # Never requests' guess: an event stream without charset is decoded as Latin-1 ("Ã©" for "é").
            line = line.decode("utf-8")
        if not line or not line.startswith("data:"):
            continue
        data = line[5:].strip()
        if data == "[DONE]":
            break
        chunk = json.loads(data)
        usage = chunk.get("usage") or usage
        for choice in chunk.get("choices") or []:
            delta = choice.get("delta") or {}
            content.append(delta.get("content") or "")
            reasoning.append(delta.get("reasoning_content") or delta.get("reasoning") or "")
    return {"choices": [{"message": {"content": "".join(content), "reasoning_content": "".join(reasoning)}}],
            "usage": usage}


class NemotronLLM(GeminiLLM):
    """NVIDIA Nemotron through build.nvidia.com (free trial, rate-limited, no daily quota published).

    Same budget, tiers, retries and usage report as GeminiLLM: only the request itself changes.
    The key comes from ``NVIDIA_API_KEY``.
    """

    def __init__(self, model: str, max_calls: int = 10, api_key: str | None = None,
                 fallback_model: str | None = None, max_flash_calls: int = 6, url: str = NVIDIA_API_URL):
        super().__init__(model, max_calls, api_key if api_key is not None else os.environ.get("NVIDIA_API_KEY", ""),
                         fallback_model, max_flash_calls)
        self.url = url
        self.provider = "Nemotron"
        self.key_name = "NVIDIA_API_KEY"
        self.timeout_s = 300.0  # whole answer; longest seen in the trial: 174 s (a dossier on Ultra)

    def _post(self, payload: dict) -> dict:
        """Streamed request: a long but living answer is never cut by the read timeout (the journal was, twice, on
        10 December); ``timeout_s`` bounds the whole answer instead."""
        import requests
        payload = {**payload, "stream": True, "stream_options": {"include_usage": True}}
        with requests.post(self.url, json=payload, timeout=(15, 90), stream=True,
                           headers={"Authorization": f"Bearer {self._key}", "Accept": "text/event-stream"}) as resp:
            if resp.status_code >= 400:
                raise LLMError(f"HTTP {resp.status_code} {resp.text[:200]}")
            return assemble_stream(resp.iter_lines(), time.monotonic() + self.timeout_s)  # bytes: decoded as UTF-8 below

    def _generate(self, prompt: str, model: str | None = None) -> str:
        model = model or self.model
        template = NEMOTRON_THINKING.get(self._thinking or "", {"enable_thinking": False})
        if model == self.fallback_model and model != self.model:
            # The light model spends its whole output on reasoning when allowed to: never on the light tier.
            template = {"enable_thinking": False}
        payload = {"model": model, "temperature": 0.7, "top_p": 0.95, "max_tokens": 16384,
                   "messages": [{"role": "system", "content": NEMOTRON_SYSTEM},
                                {"role": "user", "content": prompt}],
                   "chat_template_kwargs": template}
        t0 = time.monotonic()
        data = self._post(payload)
        seconds = time.monotonic() - t0
        message = (data.get("choices") or [{}])[0].get("message") or {}
        text = _THINK_RE.sub("", message.get("content") or "").strip()
        u = data.get("usage") or {}
        reasoning = message.get("reasoning_content") or message.get("reasoning") or ""
        details = u.get("completion_tokens_details") or {}
        self.usage.append({
            "step": self._step, "model": model, "thinking": self._thinking or "default",
            "thinking_param": "chat_template_kwargs",
            "prompt_tokens": int(u.get("prompt_tokens") or 0), "output_tokens": int(u.get("completion_tokens") or 0),
            "thoughts_tokens": int(details.get("reasoning_tokens") or 0) or len(reasoning) // 4,
            "total_tokens": int(u.get("total_tokens") or 0), "duration_s": round(seconds, 1)})
        if not text:
            raise LLMError("Réponse Nemotron vide")
        return text


def _is_transient(exc: Exception) -> bool:
    # The type name counts too: requests' ReadTimeout says only "Read timed out." (10 December trial).
    text = f"{type(exc).__name__}: {exc}"
    return any(code in text for code in ("503", "429", "504", "502", "UNAVAILABLE", "DEADLINE_EXCEEDED",
                                              "Timeout", "ConnectionError"))


class NoLLM:
    """Used when no key is configured."""
    calls = 0
    flash_calls = 0
    available = False
    usage: list = []

    def ask_json(self, prompt: str, step: str = "", thinking: str | None = None, tier: str = "flash") -> dict:
        raise LLMError("Clé GEMINI_API_KEY absente : script modèle sans IA")
