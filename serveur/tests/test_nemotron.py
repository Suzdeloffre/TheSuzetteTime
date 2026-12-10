"""Nemotron backend (essai-nemotron branch): same contract as GeminiLLM, OpenAI-compatible request."""
import pytest

from suzette.config import Settings
from suzette.generate import make_llm
from suzette.llm import GeminiLLM, LLMError, NemotronLLM, NoLLM


def _answer(content, reasoning=None, usage=None):
    msg = {"content": content}
    if reasoning:
        msg["reasoning_content"] = reasoning
    return {"choices": [{"message": msg}],
            "usage": usage or {"prompt_tokens": 100, "completion_tokens": 40, "total_tokens": 140}}


def test_request_and_usage():
    llm = NemotronLLM("super", api_key="fake", fallback_model="nano")
    sent = []
    llm._post = lambda payload: (sent.append(payload), _answer('{"ok": 1}', reasoning="x" * 400))[1]
    assert llm.ask_json("bonjour", step="journal", thinking="low") == {"ok": 1}
    p = sent[0]
    assert p["model"] == "super" and p["messages"][-1] == {"role": "user", "content": "bonjour"}
    assert p["chat_template_kwargs"] == {"enable_thinking": True, "low_effort": True}
    u = llm.usage[0]
    assert (u["step"], u["prompt_tokens"], u["output_tokens"], u["thoughts_tokens"]) == ("journal", 100, 40, 100)
    assert (llm.calls, llm.flash_calls) == (1, 1)


def test_thinking_off_and_lite_tier():
    llm = NemotronLLM("super", api_key="fake", fallback_model="nano")
    sent = []
    llm._post = lambda payload: (sent.append(payload), _answer('{"ok": 1}'))[1]
    llm.ask_json("x", thinking="off", tier="lite")
    assert sent[0]["model"] == "nano" and sent[0]["chat_template_kwargs"] == {"enable_thinking": False}
    assert (llm.calls, llm.flash_calls) == (1, 0)


def test_reasoning_in_content_is_removed():
    llm = NemotronLLM("super", api_key="fake")
    llm._post = lambda payload: _answer('<think>je réfléchis {"faux": 1}</think>\n```json\n{"ok": 2}\n```')
    assert llm.ask_json("x") == {"ok": 2}


def test_rate_limit_is_retried_then_budget_kept():
    llm = NemotronLLM("super", api_key="fake", max_calls=2)
    llm.retry_delay_s = 0
    answers = iter([LLMError("HTTP 429 Too Many Requests"), _answer('{"ok": 1}')])

    def post(payload):
        a = next(answers)
        if isinstance(a, Exception):
            raise a
        return a
    llm._post = post
    assert llm.ask_json("x") == {"ok": 1}
    assert llm.calls == 1 and llm.attempts == 2


def test_errors_name_nemotron():
    with pytest.raises(LLMError, match="NVIDIA_API_KEY"):
        NemotronLLM("super", api_key="").ask_json("x")
    llm = NemotronLLM("super", api_key="fake")
    llm._post = lambda payload: _answer("")
    with pytest.raises(LLMError, match="Nemotron"):
        llm.ask_json("x")


def test_A147_provider_choice(monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "g")
    monkeypatch.delenv("NVIDIA_API_KEY", raising=False)
    monkeypatch.delenv("SUZETTE_IA", raising=False)
    assert type(make_llm(Settings(), 10, 6)) is GeminiLLM
    assert isinstance(make_llm(Settings(llm_provider="nemotron"), 10, 6), NoLLM)  # no key: template fallback
    monkeypatch.setenv("NVIDIA_API_KEY", "n")
    assert isinstance(make_llm(Settings(llm_provider="nemotron"), 10, 6), NemotronLLM)
    monkeypatch.setenv("SUZETTE_IA", "nemotron")
    assert isinstance(make_llm(Settings(), 10, 6), NemotronLLM)
