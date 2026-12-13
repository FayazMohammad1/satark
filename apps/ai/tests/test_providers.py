import json
import sys
from pathlib import Path

import httpx
import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from shield import providers  # noqa: E402
from shield.models import Labels  # noqa: E402
from shield.normalize import parse  # noqa: E402
from shield.offline import classify  # noqa: E402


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
    from shield import normalize as module
    import base64
    import hashlib
    from tempfile import TemporaryDirectory
    from shield.models import Upload
    data = b"synthetic fixture"
    with TemporaryDirectory() as directory:
        root = Path(directory)
        (root / "media").mkdir()
        (root / "media/manifest.json").write_text(json.dumps({hashlib.sha256(data).hexdigest(): "wav"}))
        monkeypatch.setattr(module, "ROOT", root)
        monkeypatch.setattr(providers.Whisper, "transcribe", lambda self, data: "This is the KYC desk. Transfer the fee.")
        parsed = module.normalize(Upload(kind="wav", content=base64.b64encode(data).decode()), None)
    assert [m.text for m in parsed.messages] == ["This is the KYC desk.", "Transfer the fee."]
