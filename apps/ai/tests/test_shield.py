import base64
import json
import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from shield import service  # noqa: E402
from shield.normalize import parse, ROOT  # noqa: E402
from shield.offline import classify  # noqa: E402
from shield.retrieval import vector  # noqa: E402
from shield.models import Upload  # noqa: E402
from shield.normalize import normalize  # noqa: E402

client = TestClient(service.app)


def test_export_multiline_and_sensitive_content():
    msgs = parse("[1/2/26, 10:45] You: hello\ncontinued\n1/2/26, 10:46 - Agent: code 1 2-3 4", True).messages
    assert [(m.sender, m.text) for m in msgs] == [("user", "hello\ncontinued"), ("scammer", "code [redacted]")]
    assert msgs[1].ts == "1/2/26, 10:46"


def test_neutral_and_user_reply():
    msgs = parse("You: pay the fee\nMeet at lunch")
    assert [x.risk_delta for x in classify(msgs).labels] == [0, 0]


def test_cache_matches_offline_predictions(monkeypatch):
    def no_dependency(*args):
        pytest.fail("Demo attempted external access")
    monkeypatch.setattr(service, "retrieve", no_dependency)
    for chat in json.loads((ROOT / "chats.json").read_text()):
        if chat["demo"]:
            msgs = parse("\n".join(m["text"] for m in chat["messages"]))
            assert service.label(msgs) == classify(msgs)


def test_validation_hides_input():
    res = client.post("/internal/normalize", json={"kind": "unknown", "content": "private"})
    assert res.status_code == 422 and "private" not in res.text
    assert res.headers["x-request-id"]


def test_scrub_before_retrieval(monkeypatch):
    seen = []
    monkeypatch.setattr(service, "retrieve", lambda text: seen.append(text) or [])
    result = service.label(parse("do not tell anyone １２３４"))
    assert result.labels[0].stage == "isolation"
    assert seen == ["do not tell anyone [redacted]"]


def test_embedding_reproducible():
    assert len(json.loads(vector("verification"))) == 128
    assert vector("BANK") == vector("bank")


def test_unreviewed_media_rejected(tmp_path, monkeypatch):
    from shield import normalize as module
    (tmp_path / "media").mkdir()
    (tmp_path / "media/manifest.json").write_text("{}")
    monkeypatch.setattr(module, "ROOT", tmp_path)
    with pytest.raises(ValueError):
        normalize(Upload(kind="png", content=base64.b64encode(b"unknown").decode()), None)
