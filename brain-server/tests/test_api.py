from datetime import datetime
from unittest.mock import patch

import pytest
from fastapi.testclient import TestClient

from brain.errors import ModelUnavailable
from brain.main import app

client = TestClient(app)


def _post(text: str, model_reply: str):
    with patch("brain.main.call_model", return_value=model_reply):
        return client.post("/parse-intent", json={"text": text})


def test_health_reports_status_and_provider(monkeypatch):
    monkeypatch.setenv("BRAIN_PROVIDER", "anthropic")
    assert client.get("/health").json() == {"status": "ok", "provider": "anthropic"}


def test_phone_clock_is_what_the_model_is_given():
    with patch("brain.main.call_model", return_value='{"intent": "Unknown", "slots": {}}') as mock_call:
        client.post(
            "/parse-intent",
            json={"text": "remind me in 20 minutes", "now": "2026-11-15T18:10:00+02:00"},
        )

    mock_call.assert_called_once_with("remind me in 20 minutes", "2026-11-15T18:10:00+02:00")


@pytest.mark.parametrize("bad_now", ["not a time", "2026-11-15T18:10:00", ""])
def test_unusable_phone_clock_falls_back_to_server_clock(bad_now):
    with patch("brain.main.call_model", return_value='{"intent": "Unknown", "slots": {}}') as mock_call:
        resp = client.post("/parse-intent", json={"text": "open camera", "now": bad_now})

    assert resp.status_code == 200
    now_iso = mock_call.call_args.args[1]
    assert now_iso != bad_now
    assert datetime.fromisoformat(now_iso).tzinfo is not None


def test_model_unavailable_is_a_503_with_the_reason():
    with patch("brain.main.call_model", side_effect=ModelUnavailable("Anthropic rejected the API key")):
        resp = client.post("/parse-intent", json={"text": "open camera"})

    assert resp.status_code == 503
    assert resp.json() == {"detail": "Anthropic rejected the API key"}


def test_unexpected_model_failure_is_a_503_not_a_crash():
    with patch("brain.main.call_model", side_effect=RuntimeError("boom")):
        resp = client.post("/parse-intent", json={"text": "open camera"})

    assert resp.status_code == 503
    assert "boom" not in resp.text


def test_open_app_end_to_end():
    resp = _post(
        "open spotify",
        '{"intent": "OpenApp", "slots": {"app_name": "spotify"}}',
    )
    assert resp.status_code == 200
    assert resp.json() == {"intent": "OpenApp", "slots": {"app_name": "spotify"}}


def test_gibberish_model_output_becomes_unknown():
    resp = _post("asdkfjaslkdfj", "I'm not sure what you mean")
    assert resp.status_code == 200
    assert resp.json() == {"intent": "Unknown", "slots": {}}


def test_call_end_to_end():
    resp = _post(
        "call mom",
        '{"intent": "Call", "slots": {"contact_name": "mom"}}',
    )
    assert resp.json() == {"intent": "Call", "slots": {"contact_name": "mom", "phone_number": None}}


def test_create_reminder_end_to_end():
    resp = _post(
        "remind me to take out the trash at 6pm",
        '{"intent": "CreateReminder", "slots": {"title": "take out the trash", "time": "2026-09-10T18:00:00"}}',
    )
    body = resp.json()
    assert body["intent"] == "CreateReminder"
    assert body["slots"]["title"] == "take out the trash"
