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


# --- V3: Nemotron Ultra as the backup of an overloaded Gemini, in place of Flash-Lite ---

def _gemini_with_backup(gemini_answers, backup_answers, **kw):
    """GeminiLLM whose requests are scripted; returns (llm, list of models used in order)."""
    backup = NemotronLLM("ultra", api_key="nv", fallback_model="lightning")
    llm = GeminiLLM("flash", api_key="g", fallback_model="lite", backup=backup, **kw)
    llm.retry_delay_s = 0
    used = []
    g, b = iter(gemini_answers), iter(backup_answers)

    def answer(it, model):
        used.append(model)
        a = next(it)
        if isinstance(a, Exception):
            raise a
        return a
    llm._generate = lambda prompt, model=None: answer(g, model)
    backup._post = lambda payload: _answer(answer(b, payload["model"]))
    return llm, used


def test_A148_overloaded_flash_falls_back_to_nemotron_before_flash_lite():
    llm, used = _gemini_with_backup([RuntimeError("503 UNAVAILABLE")], ['{"ok": 1}'])
    assert llm.ask_json("x", step="journal", thinking="low") == {"ok": 1}
    assert used == ["flash", "ultra"]
    assert (llm.calls, llm.flash_calls) == (1, 0)  # a backup call never uses the Flash budget
    assert llm.usage[-1]["model"] == "ultra" and llm.usage[-1]["step"] == "journal"
    assert llm.notes == ["journal : Gemini indisponible, rédigé par ultra (secours)"]


def test_A148_lite_tier_and_spent_flash_budget_use_the_backup():
    llm, used = _gemini_with_backup([RuntimeError("429 RESOURCE_EXHAUSTED")], ['{"ok": 1}'])
    assert llm.ask_json("x", step="tri", thinking="off", tier="lite") == {"ok": 1}
    assert used == ["lite", "ultra"]  # Ultra even for light tasks (Lightning lost long versions)
    llm, used = _gemini_with_backup([], ['{"ok": 2}'], max_flash_calls=0)
    assert llm.ask_json("x", step="dossier_1", thinking="low") == {"ok": 2}
    assert used == ["ultra"] and llm.flash_calls == 0


def test_A149_retired_backup_never_stops_the_plan():
    gone = LLMError('HTTP 410 {"title":"Gone","detail":"has reached its end of life"}')
    llm, used = _gemini_with_backup([RuntimeError("503 UNAVAILABLE"), '{"ok": 1}', '{"ok": 2}'], [gone])
    assert llm.ask_json("x", step="journal") == {"ok": 1}
    assert used == ["flash", "ultra", "flash"] and llm.flash_calls == 1
    assert any("Secours ultra en échec (HTTP 410" in n for n in llm.notes)
    # Disabled for the rest of the run: the next overloaded call never tries it again.
    llm._generate = (lambda answers: lambda prompt, model=None: (used.append(model), next(answers))[1])(
        iter(['{"ok": 3}']))
    used.clear()
    assert llm.ask_json("x", step="tri", tier="lite") == {"ok": 3}
    assert used == ["lite"]


def test_A149_unreadable_backup_answer_moves_on_to_gemini():
    llm, used = _gemini_with_backup([RuntimeError("503 UNAVAILABLE"), '{"ok": 1}'], ["pas du JSON"])
    assert llm.ask_json("x") == {"ok": 1} and used == ["flash", "ultra", "flash"]


def test_A148_without_nvidia_key_gemini_behaves_as_before(monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "g")
    monkeypatch.delenv("NVIDIA_API_KEY", raising=False)
    monkeypatch.delenv("SUZETTE_IA", raising=False)
    assert make_llm(Settings(), 10, 6).backup is None
    monkeypatch.setenv("NVIDIA_API_KEY", "n")
    llm = make_llm(Settings(), 10, 6)
    assert type(llm) is GeminiLLM and llm.backup.model == Settings().nemotron_model
    assert make_llm(Settings(llm_backup="none"), 10, 6).backup is None
    monkeypatch.delenv("GEMINI_API_KEY")
    assert type(make_llm(Settings(), 10, 6)) is NemotronLLM  # no Gemini key: the backup alone


def test_A148_backup_events_reach_the_report_alerts():
    from suzette.generate import _ask
    llm, _ = _gemini_with_backup([RuntimeError("503 UNAVAILABLE")], ['{"ok": 1}'])
    alerts = []
    assert _ask(llm, alerts, "x", "journal", "low", "flash", "Journal") == {"ok": 1}
    assert alerts == ["journal : Gemini indisponible, rédigé par ultra (secours)"] and llm.notes == []


def test_A149_read_timeout_is_transient():
    # Regression (10 December trial): requests' ReadTimeout says only "Read timed out.", the journal was never retried.
    from suzette.llm import _is_transient
    import requests
    assert _is_transient(requests.exceptions.ReadTimeout("HTTPSConnectionPool(...): Read timed out."))
    llm = NemotronLLM("ultra", api_key="nv")
    llm.retry_delay_s = 0
    answers = iter([requests.exceptions.ReadTimeout("Read timed out."), _answer('{"ok": 1}')])

    def post(payload):
        a = next(answers)
        if isinstance(a, Exception):
            raise a
        return a
    llm._post = post
    assert llm.ask_json("x", step="journal") == {"ok": 1}


def test_A149_backup_timeout_or_time_budget_disables_it():
    import requests
    llm, used = _gemini_with_backup([RuntimeError("503 UNAVAILABLE"), '{"ok": 1}', RuntimeError("503"), '{"ok": 2}'],
                                    [requests.exceptions.ReadTimeout("Read timed out.")])
    assert llm.ask_json("x", step="dossier_1") == {"ok": 1} and used == ["flash", "ultra", "flash"]
    used.clear()
    assert llm.ask_json("x", step="dossier_2") == {"ok": 2} and used == ["flash", "lite"]  # backup off: as before V3
    llm, used = _gemini_with_backup([RuntimeError("503 UNAVAILABLE"), '{"ok": 1}'], ['{"never": 1}'])
    llm.backup_spent_s = llm.backup_budget_s
    assert llm.ask_json("x") == {"ok": 1} and used == ["flash", "lite"]


def test_A148_hard_gemini_error_tries_the_backup_before_the_template():
    # 2 December: 402 RESOURCE_EXHAUSTED (not transient) sent the night straight to the template script.
    llm, used = _gemini_with_backup([RuntimeError("402 RESOURCE_EXHAUSTED prepaid credits")], ['{"ok": 1}'])
    assert llm.ask_json("x", step="journal") == {"ok": 1} and used == ["flash", "ultra"]
    gone = LLMError("HTTP 410 Gone")
    llm, used = _gemini_with_backup([RuntimeError("402 RESOURCE_EXHAUSTED")], [gone])
    with pytest.raises(LLMError, match="402"):
        llm.ask_json("x", step="journal")
    assert used == ["flash", "ultra"]  # Gemini is not asked again after a hard error


def test_hard_gemini_error_without_backup_fails_at_once_as_before():
    llm = GeminiLLM("flash", api_key="g", fallback_model="lite")
    used = []
    llm._generate = lambda prompt, model=None: (used.append(model), (_ for _ in ()).throw(RuntimeError("402 X")))
    with pytest.raises(LLMError, match="402"):
        llm.ask_json("x")
    assert used == ["flash"]


def test_stream_is_assembled_and_bounded():
    from suzette.llm import assemble_stream
    lines = ['data: {"choices":[{"delta":{"reasoning_content":"je pense"}}]}', "",
             'data: {"choices":[{"delta":{"content":"{\\"ok\\": "}}]}',
             'data: {"choices":[{"delta":{"content":"1}"}}]}',
             'data: {"choices":[],"usage":{"prompt_tokens":5,"completion_tokens":7,"total_tokens":12}}', "data: [DONE]"]
    d = assemble_stream(lines)
    assert d["choices"][0]["message"] == {"content": '{"ok": 1}', "reasoning_content": "je pense"}
    assert d["usage"]["total_tokens"] == 12
    with pytest.raises(LLMError, match="Timeout"):
        assemble_stream(lines, deadline=0.0)


def test_stream_bytes_are_utf8():
    # Regression (10 December): "libÃ©rÃ©" instead of "libéré" when requests decoded the stream as Latin-1.
    from suzette.llm import assemble_stream
    line = 'data: {"choices":[{"delta":{"content":"libéré à Besançon"}}]}'.encode("utf-8")
    assert assemble_stream([line, b"data: [DONE]"])["choices"][0]["message"]["content"] == "libéré à Besançon"


def test_A148_backup_writes_without_reasoning():
    llm, _ = _gemini_with_backup([RuntimeError("503 UNAVAILABLE")], ['{"ok": 1}'])
    sent = []
    post = llm.backup._post
    llm.backup._post = lambda payload: (sent.append(payload), post(payload))[1]
    llm.ask_json("x", step="journal", thinking="low")
    assert sent[0]["chat_template_kwargs"] == {"enable_thinking": False}
