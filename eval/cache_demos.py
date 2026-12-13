"""Write a reviewed candidate demo cache from live provider outputs."""
import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "apps/ai"))
from shield.normalize import parse  # noqa: E402
from shield.providers import provider  # noqa: E402
from shield.retrieval import retrieve  # noqa: E402
from shield.service import fingerprint, validate_labels  # noqa: E402


def build():
    llm = provider()
    if llm is None:
        raise SystemExit("Configure LLM_PROVIDER, LLM_API_KEY, LLM_MODEL and DATABASE_URL.")
    entries = {}
    for chat in json.loads((ROOT / "eval/chats.json").read_text()):
        if chat["demo"]:
            messages = parse("\n".join(row["text"] for row in chat["messages"]))
            examples = retrieve(" ".join(m.text for m in messages.messages))
            result = validate_labels(messages, llm.label(messages, examples))
            entries[fingerprint(messages)] = result.model_dump()
    return entries


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="New output file for review")
    args = parser.parse_args()
    data = build()
    with args.output.open("x") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")
