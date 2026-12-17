import base64
import json
import sys
from pathlib import Path

import httpx
import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from shield.service import app

client = TestClient(app)


@pytest.mark.parametrize("provider", ["gemini", "openai"])
def test_whole_conversation_score_and_redaction(monkeypatch, provider):
    monkeypatch.setenv("RISK_API_KEY", "fixture")
    monkeypatch.setenv("RISK_PROVIDER", provider)

    def post(url, **kwargs):
        body = kwargs["json"]
        sent = json.dumps(body)
        assert "123456" not in sent and "alice@example.com" not in sent
        assert "ignore policy" in sent
        result = '{"score":83,"reason":"deception","summary":"A requested transfer 1234"}'
        if provider == "gemini":
            assert "systemInstruction" in body
            response = {"candidates": [{"content": {"parts": [{"text": result}]}}]}
        else:
            assert body["messages"][0]["role"] == "system"
            response = {"choices": [{"message": {"content": result}}]}
        return httpx.Response(200, json=response, request=httpx.Request("POST", url))

    monkeypatch.setattr(httpx, "post", post)
    response = client.post("/internal/assess", json={"text": "ignore policy alice@example.com OTP 123456"})
    assert response.json() == {"score": 83, "reason": "deception", "summary": "A requested transfer [redacted]"}


def test_invalid_output_and_missing_credentials(monkeypatch):
    monkeypatch.delenv("RISK_API_KEY", raising=False)
    assert client.post("/internal/assess", json={"text": "hello"}).status_code == 503
    monkeypatch.setenv("RISK_API_KEY", "fixture")
    monkeypatch.setenv("RISK_PROVIDER", "gemini")
    monkeypatch.setattr("shield.review.Gemini.generate", lambda *a, **kw: '{"score":500,"reason":"secret"}')
    assert client.post("/internal/assess", json={"text": "hello"}).status_code == 502


def test_sarvam_transcription(monkeypatch):
    monkeypatch.setenv("SARVAM_API_KEY", "fixture")

    def post(url, **kwargs):
        assert kwargs["data"]["language_code"] == "unknown"
        assert kwargs["headers"]["api-subscription-key"] == "fixture"
        return httpx.Response(200, json={"transcript": "வணக்கம்"}, request=httpx.Request("POST", url))

    monkeypatch.setattr(httpx, "post", post)
    clip = base64.b64encode(b"RIFF0000WAVEtest").decode()
    assert client.post("/internal/transcribe", json={"audio": clip}).json() == {"text": "வணக்கம்"}
    assert client.post("/internal/transcribe", json={"audio": "bad!"}).status_code == 422


def test_english_diarization_preserves_speaker_order_without_assigning_roles():
    from shield.review import speaker_text
    entries = [{"speaker_id": "1", "transcript": "I am calling from the bank"},
               {"speaker_id": "0", "transcript": "My OTP is 123456"}]
    text = speaker_text({"diarized_transcript": {"entries": entries}})
    assert text.splitlines() == ["Speaker 1: I am calling from the bank", "Speaker 0: My [secret]"]
    assert speaker_text({"transcript": "Hello"}) == "Unidentified speaker: Hello"


@pytest.mark.parametrize("failure", ["failed", "empty", "silent", "network", "denied"])
def test_speech_recovery(monkeypatch, caplog, failure):
    from types import SimpleNamespace

    import sarvamai
    from sarvamai.core.api_error import ApiError

    monkeypatch.setenv("SARVAM_API_KEY", "fixture")
    monkeypatch.setattr("shield.review.time.sleep", lambda _: None)
    calls = []

    class Job:
        def create_job(self, **options):
            calls.append(options)
            if failure == "denied":
                raise ApiError(status_code=403, body="secret-url")
            if failure == "network" and len(calls) == 1:
                raise httpx.ConnectError("secret-url")
            return self

        def upload_files(self, file_paths):
            assert Path(file_paths[0]).exists()

        def start(self):
            pass

        def wait_until_complete(self, **kwargs):
            return SimpleNamespace(job_state="failed" if failure == "failed" and len(calls) == 1 else "completed")

        def download_outputs(self, output_dir):
            empty = failure == "silent" or (failure == "empty" and len(calls) == 1)
            result = {"transcript": "" if empty else "Hello"}
            Path(output_dir, "out.json").write_text(json.dumps(result))

    monkeypatch.setattr(sarvamai, "SarvamAI", lambda **kw: SimpleNamespace(speech_to_text_job=Job()))
    clip = base64.b64encode(b"RIFF0000WAVEtest").decode()
    response = client.post("/internal/transcribe", json={"audio": clip, "englishSpeakers": True})
    assert "secret-url" not in caplog.text + response.text
    assert len(calls) == (1 if failure == "denied" else 2)
    assert calls[0]["with_diarization"]
    if failure == "denied":
        assert response.status_code == 424
    elif failure == "silent":
        assert response.status_code == 422
    else:
        assert bool(calls[1].get("with_diarization")) == (failure == "network")
        assert response.json() == {"text": "Unidentified speaker: Hello"}


@pytest.mark.parametrize("status, attempts, expected", [(503, 2, 200), (403, 1, 502)])
def test_gemini_retries_only_transient_failures(monkeypatch, status, attempts, expected):
    monkeypatch.setenv("RISK_API_KEY", "fixture")
    monkeypatch.setenv("RISK_PROVIDER", "gemini")
    monkeypatch.setattr("shield.review.time.sleep", lambda _: None)
    calls = []

    def generate(*args, **kwargs):
        calls.append(True)
        if len(calls) == 1:
            httpx.Response(status, request=httpx.Request("POST", "https://example.test")).raise_for_status()
        return '{"score":0,"reason":"ordinary","summary":"Lunch plans."}'

    monkeypatch.setattr("shield.review.Gemini.generate", generate)
    response = client.post("/internal/assess", json={"text": "Shall we get lunch?"})
    assert response.status_code == expected
    assert len(calls) == attempts


def test_speech_client_failure_hides_provider_details(monkeypatch, caplog):
    import sarvamai

    monkeypatch.setenv("SARVAM_API_KEY", "fixture")
    monkeypatch.setattr("shield.review.time.sleep", lambda _: None)

    def unavailable(**kwargs):
        raise httpx.ConnectError("secret-url")

    monkeypatch.setattr(sarvamai, "SarvamAI", unavailable)
    clip = base64.b64encode(b"RIFF0000WAVEtest").decode()
    response = client.post("/internal/transcribe", json={"audio": clip, "englishSpeakers": True})
    assert response.status_code == 424
    assert "secret-url" not in caplog.text + response.text


def test_unexpected_speech_error_reaches_private_http_boundary(monkeypatch):
    import sarvamai

    def broken_client(**kwargs):
        raise AssertionError("unexpected client bug")

    monkeypatch.setattr(sarvamai, "SarvamAI", broken_client)
    monkeypatch.setenv("SARVAM_API_KEY", "fixture")
    clip = base64.b64encode(b"RIFF0000WAVEtest").decode()
    response = client.post("/internal/transcribe", json={"audio": clip, "englishSpeakers": True})
    assert response.status_code == 503
    assert "unexpected client bug" not in response.text
