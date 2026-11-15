"""One opt-in test that actually calls the configured model provider, to
confirm the full pipe works: server -> model -> schema-valid JSON.

Per design.txt / the grilling session: we don't try to test the model's
judgment with a big matrix of phrasings (that's not deterministic and not
really testable) - this is just a pipeline smoke test. For a look at
accuracy and latency across phrasings, run scripts/dev/eval-model.py.

Run explicitly with: pytest -m live
Requires, depending on BRAIN_PROVIDER (see brain/model_client.py):
  anthropic (default) - ANTHROPIC_API_KEY in brain-server/.env; this makes
                        one real, billed request (a fraction of a cent)
  ollama              - ollama running locally with the model pulled
"""

from pathlib import Path

import pytest
from dotenv import load_dotenv

from brain.schema import parse_model_output
from brain.model_client import call_model

load_dotenv(Path(__file__).resolve().parent.parent / ".env")


@pytest.mark.live
def test_live_model_produces_schema_valid_output():
    raw = call_model("open spotify", now_iso="2026-09-10T12:00:00+00:00")
    parsed = parse_model_output(raw)

    assert parsed.intent == "OpenApp"
    assert parsed.slots.app_name.lower() == "spotify"
