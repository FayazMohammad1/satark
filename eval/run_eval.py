"""Score fresh offline or provider predictions without loading the demo cache."""
import argparse
import json
import os
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "apps/ai"))
from shield.normalize import parse  # noqa: E402
from shield.offline import classify  # noqa: E402
from shield.providers import provider  # noqa: E402
from shield.retrieval import retrieve  # noqa: E402


def evaluate(mode):
    os.environ["LLM_PROVIDER"] = mode
    llm = provider()
    correct, totals = Counter(), Counter()
    failed = []
    normal_pass = 0
    print(f"Fresh {mode} predictions")
    for chat in json.loads((ROOT / "eval/chats.json").read_text()):
        messages = parse("\n".join(row["text"] for row in chat["messages"]))
        if llm:
            examples = retrieve(" ".join(m.text for m in messages.messages))
            predictions = llm.label(messages, examples)
        else:
            predictions = classify(messages)
        hits = 0
        for row, message, label in zip(chat["messages"], messages.messages, predictions.labels, strict=True):
            if label.message_id != message.message_id:
                raise ValueError("Prediction order mismatch")
            stage = row["stage"]
            totals[stage] += 1
            correct[stage] += stage == label.stage
            hits += stage == label.stage
        if chat["normal"]:
            normal_pass += all(label.risk_delta == 0 for label in predictions.labels)
        if chat["demo"]:
            print(f"{chat['id']}: {hits}/{len(predictions.labels)}")
            if hits / len(predictions.labels) < .8:
                failed.append(chat["id"])
    for stage, total in totals.items():
        print(f"{stage}: {correct[stage]}/{total} ({correct[stage]/total:.1%})")
    print(f"Overall: {sum(correct.values())}/{sum(totals.values())}. Normal chats at zero: {normal_pass}/20.")
    return bool(failed)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--provider", choices=["offline", "gemini", "openai"], default="offline")
    sys.exit(evaluate(parser.parse_args().provider))
