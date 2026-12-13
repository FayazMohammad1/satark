import base64
import hashlib
import json
import subprocess
import sys
from pathlib import Path

import httpx
import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from shield import normalize as module
from shield import providers
from shield.models import Labels, Upload
from shield.normalize import parse
from shield.offline import classify


@pytest.mark.parametrize("adapter", [providers.OpenAI, providers.Gemini])
def test_provider_sends_structured_schema_and_examples(monkeypatch, adapter):
    msgs = parse("This is the KYC desk.")
    expected = classify(msgs)
    payload = expected.model_dump_json()
    calls = []

    def post(url, **kwargs):
        calls.append(kwargs["json"])
        response = ({"choices": [{"message": {"content": payload}}]} if adapter is providers.OpenAI else
                    {"candidates": [{"content": {"parts": [{"text": payload}]}}]})
        return httpx.Response(200, json=response, request=httpx.Request("POST", url))
    monkeypatch.setattr(providers.httpx, "post", post)
    assert adapter("fixture", "test").label(msgs, ["synthetic retrieved script"]) == expected
    sent = json.dumps(calls[0])
    assert "synthetic retrieved script" in sent
    assert Labels.model_json_schema()["title"] in sent


def test_whisper_preserves_sentence_boundaries(monkeypatch):
    from tempfile import TemporaryDirectory

    data = b"synthetic fixture"
    with TemporaryDirectory() as directory:
        root = Path(directory)
        (root / "media").mkdir()
        (root / "media/manifest.json").write_text(json.dumps({hashlib.sha256(data).hexdigest(): "wav"}))
        monkeypatch.setattr(module, "ROOT", root)
        monkeypatch.setattr(providers.Whisper, "transcribe", lambda self, data: "This is the KYC desk. Transfer the fee.")
        parsed = module.normalize(Upload(kind="wav", content=base64.b64encode(data).decode()), None)
    assert [m.text for m in parsed.messages] == ["This is the KYC desk.", "Transfer the fee."]


def test_ocr_provider_failure_logs_fallback_without_input(tmp_path, monkeypatch, caplog):
    data = b"reviewed fixture"
    media = tmp_path / "media"
    media.mkdir()
    (media / "manifest.json").write_text(json.dumps({hashlib.sha256(data).hexdigest(): "png"}))
    monkeypatch.setattr(module, "ROOT", tmp_path)

    def fail_ocr(self, data, mime):
        raise RuntimeError("private provider detail")

    def local_ocr(args, **kwargs):
        assert args[0] == "tesseract"
        assert kwargs["input"] == data
        return subprocess.CompletedProcess(args, 0, stdout=b"You: Hello")

    monkeypatch.setattr(providers.OpenAI, "ocr", fail_ocr)
    monkeypatch.setattr(module.subprocess, "run", local_ocr)
    upload = Upload(kind="png", content=base64.b64encode(data).decode())
    messages = module.normalize(upload, providers.OpenAI("fixture", "test")).messages
    assert [(m.sender, m.text) for m in messages] == [("user", "Hello")]
    assert "Provider OCR failed, retrying with Tesseract" in caplog.messages
    assert "private provider detail" not in caplog.text
