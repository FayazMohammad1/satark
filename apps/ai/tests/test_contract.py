import json
import sys
from pathlib import Path
from typing import get_args

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "apps/ai"))
from shield.models import Stage, Tactic  # noqa: E402


def test_taxonomy_matches_both_contracts_and_model():
    for key, field, enum in [("stages", "stage", Stage), ("tactics", "tactics", Tactic)]:
        values = json.loads((ROOT / f"packages/taxonomy/{key}.json").read_text())["values"]
        assert values == list(get_args(enum))
        for api in ["internal", "public"]:
            spec = json.loads((ROOT / f"packages/contracts/{api}.json").read_text())
            schema = spec["components"]["schemas"]["Label"]["properties"][field]
            assert schema.get("items", schema)["enum"] == values
