"""The Anthropic provider, with the SDK client mocked - no network, no key.
This checks the request we build and how we read the response, not the
model's judgment (see test_sanity_live.py for the one live pipe check)."""

from types import SimpleNamespace
from unittest.mock import MagicMock, patch

import anthropic
import httpx
import pytest

from brain import anthropic_client
from brain.anthropic_client import INTENT_SCHEMA, MODEL_NAME, call_model, warm_up
from brain.errors import ModelUnavailable
from brain.prompt import SYSTEM_PROMPT
from brain.schema import parse_model_output

NOW = "2026-11-15T18:10:00+02:00"
OPEN_CAMERA = '{"intent": "OpenApp", "slots": {"app_name": "camera"}}'


def _response(*blocks, stop_reason="end_turn"):
    return SimpleNamespace(content=list(blocks), stop_reason=stop_reason)


def _text(text):
    return SimpleNamespace(type="text", text=text)


def _thinking():
    return SimpleNamespace(type="thinking", thinking="")


@pytest.fixture
def client(monkeypatch):
    monkeypatch.delenv("BRAIN_ANTHROPIC_THINKING", raising=False)
    fake = MagicMock()
    fake.messages.create.return_value = _response(_text(OPEN_CAMERA))
    with patch.object(anthropic_client, "_get_client", return_value=fake):
        yield fake


def _sent(client) -> dict:
    _, kwargs = client.messages.create.call_args
    return kwargs


def test_request_uses_haiku_low_effort_and_the_intent_schema(client):
    assert call_model("open camera", NOW) == OPEN_CAMERA

    sent = _sent(client)
    assert sent["model"] == MODEL_NAME == "claude-haiku-5-5"
    assert sent["system"] == SYSTEM_PROMPT
    assert sent["output_config"]["effort"] == "low"
    assert sent["output_config"]["format"] == {"type": "json_schema", "schema": INTENT_SCHEMA}


def test_request_sends_no_sampling_params(client):
    call_model("open camera", NOW)

    # This model rejects non-default temperature/top_p/top_k with a 400.
    assert not {"temperature", "top_p", "top_k"} & _sent(client).keys()


def test_command_and_time_go_in_the_user_message(client):
    call_model("close spotify", NOW)

    messages = _sent(client)["messages"]
    assert [m["role"] for m in messages] == ["user"]
    assert "close spotify" in messages[0]["content"]
    assert NOW in messages[0]["content"]
    assert "Sunday" in messages[0]["content"]


def test_thinking_is_left_to_the_model_default(client):
    call_model("open camera", NOW)

    assert "thinking" not in _sent(client)


def test_thinking_can_be_disabled_for_measurement(client, monkeypatch):
    monkeypatch.setenv("BRAIN_ANTHROPIC_THINKING", "disabled")

    call_model("open camera", NOW)

    assert _sent(client)["thinking"] == {"type": "disabled"}


def test_answer_is_read_from_the_text_block_not_the_first_block(client):
    client.messages.create.return_value = _response(_thinking(), _text(OPEN_CAMERA))

    assert call_model("open camera", NOW) == OPEN_CAMERA


@pytest.mark.parametrize("stop_reason", ["refusal", "max_tokens"])
def test_refusal_or_truncation_becomes_unknown(client, stop_reason):
    client.messages.create.return_value = _response(_text('{"intent": "Open'), stop_reason=stop_reason)

    raw = call_model("open camera", NOW)

    assert raw == ""
    assert parse_model_output(raw).intent == "Unknown"


def test_response_with_no_text_block_becomes_unknown(client):
    client.messages.create.return_value = _response(_thinking())

    assert parse_model_output(call_model("open camera", NOW)).intent == "Unknown"


def _status_error(cls, status):
    request = httpx.Request("POST", "https://api.anthropic.com/v1/messages")
    return cls("boom", response=httpx.Response(status, request=request), body=None)


@pytest.mark.parametrize(
    "error, expected",
    [
        (_status_error(anthropic.AuthenticationError, 401), "API key"),
        (_status_error(anthropic.RateLimitError, 429), "rate limit"),
        (_status_error(anthropic.InternalServerError, 500), "500"),
        (
            anthropic.APIConnectionError(
                request=httpx.Request("POST", "https://api.anthropic.com/v1/messages")
            ),
            "reach",
        ),
    ],
)
def test_api_failures_surface_as_model_unavailable(client, error, expected):
    client.messages.create.side_effect = error

    with pytest.raises(ModelUnavailable, match=expected):
        call_model("open camera", NOW)


def test_missing_credential_surfaces_as_model_unavailable(client):
    # What anthropic 2.8.0 raises when neither a key nor a token is configured.
    client.messages.create.side_effect = TypeError(
        "Could not resolve authentication method. Expected one of api_key, "
        "auth_token, or credentials to be set."
    )

    with pytest.raises(ModelUnavailable, match="no Anthropic API key"):
        call_model("open camera", NOW)


def test_an_unrelated_type_error_is_not_swallowed(client):
    client.messages.create.side_effect = TypeError("unexpected keyword argument 'x'")

    with pytest.raises(TypeError, match="unexpected keyword"):
        call_model("open camera", NOW)


def test_warm_up_makes_no_request(client):
    warm_up()

    client.messages.create.assert_not_called()


def test_schema_offers_exactly_the_fixed_intents():
    intents = [branch["properties"]["intent"]["const"] for branch in INTENT_SCHEMA["anyOf"]]

    assert sorted(set(intents)) == [
        "Call",
        "CloseApp",
        "CreateCalendarEvent",
        "CreateReminder",
        "OpenApp",
        "Unknown",
    ]
    # No freeform escape hatch anywhere in the schema.
    for branch in INTENT_SCHEMA["anyOf"]:
        assert branch["additionalProperties"] is False
        assert branch["properties"]["slots"]["additionalProperties"] is False
