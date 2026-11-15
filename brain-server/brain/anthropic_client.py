"""The hosted provider (default): Claude Haiku 5.5 via the Anthropic API.
Text -> raw text only, same contract as ollama_client. The JSON schema sent
with the request constrains what the model can emit, but it is not the
gate - schema.py's Pydantic validation still decides what reaches the phone.

Credentials come from the environment (ANTHROPIC_API_KEY, normally via
brain-server/.env) - never from code."""

import os

import anthropic

from brain.errors import ModelUnavailable
from brain.prompt import SYSTEM_PROMPT, build_user_message

MODEL_NAME = "claude-haiku-5-5"

# Thinking is on by default for this model and counts toward max_tokens, so
# the cap leaves room for it on top of the (tiny) JSON answer.
MAX_TOKENS = 2048
EFFORT = "low"
REQUEST_TIMEOUT_S = 15.0


def _shape(intent: str, slots: dict, required: list[str]) -> dict:
    return {
        "type": "object",
        "properties": {
            "intent": {"const": intent},
            "slots": {
                "type": "object",
                "properties": slots,
                "required": required,
                "additionalProperties": False,
            },
        },
        "required": ["intent", "slots"],
        "additionalProperties": False,
    }


_STR = {"type": "string"}
_DATETIME = {"type": "string", "format": "date-time"}

# The seven shapes from design.txt section 6, one branch each.
INTENT_SCHEMA = {
    "anyOf": [
        _shape("OpenApp", {"app_name": _STR}, ["app_name"]),
        _shape("CloseApp", {"app_name": _STR}, ["app_name"]),
        _shape("Call", {"contact_name": _STR}, ["contact_name"]),
        _shape("Call", {"phone_number": _STR}, ["phone_number"]),
        _shape(
            "CreateCalendarEvent",
            {"title": _STR, "start_time": _DATETIME, "end_time": _DATETIME},
            ["title", "start_time"],
        ),
        _shape("CreateReminder", {"title": _STR, "time": _DATETIME}, ["title", "time"]),
        _shape("Unknown", {}, []),
    ]
}

_client: anthropic.Anthropic | None = None


def _get_client() -> anthropic.Anthropic:
    global _client
    if _client is None:
        _client = anthropic.Anthropic(timeout=REQUEST_TIMEOUT_S, max_retries=1)
    return _client


def _thinking_disabled() -> bool:
    # A/B switch for scripts/dev/eval-model.py; unset means the model default.
    return os.environ.get("BRAIN_ANTHROPIC_THINKING", "").strip().lower() == "disabled"


def call_model(text: str, now_iso: str) -> str:
    kwargs: dict = {
        "model": MODEL_NAME,
        "max_tokens": MAX_TOKENS,
        "system": SYSTEM_PROMPT,
        "messages": [{"role": "user", "content": build_user_message(text, now_iso)}],
        "output_config": {
            "effort": EFFORT,
            "format": {"type": "json_schema", "schema": INTENT_SCHEMA},
        },
    }
    if _thinking_disabled():
        kwargs["thinking"] = {"type": "disabled"}

    try:
        response = _get_client().messages.create(**kwargs)
    except TypeError as e:
        # What the SDK (2.8.0) raises when no credential is configured at all.
        if "authentication" not in str(e).lower():
            raise
        raise ModelUnavailable("no Anthropic API key configured on the server") from e
    except anthropic.AuthenticationError as e:
        raise ModelUnavailable("Anthropic rejected the API key") from e
    except anthropic.RateLimitError as e:
        raise ModelUnavailable("Anthropic rate limit hit, try again shortly") from e
    except anthropic.APIStatusError as e:
        raise ModelUnavailable(f"Anthropic API error {e.status_code}") from e
    except anthropic.APIConnectionError as e:
        raise ModelUnavailable("couldn't reach the Anthropic API") from e

    # A refusal or a truncated answer is not a usable intent. Returning ""
    # lets schema.py turn it into Unknown, same as any other bad output.
    if response.stop_reason in ("refusal", "max_tokens"):
        return ""

    # The answer is not necessarily the first block: thinking blocks can
    # come before it.
    return next((block.text for block in response.content if block.type == "text"), "")


def warm_up() -> None:
    """Nothing to load for a hosted model. Deliberately no request here: a
    server restart shouldn't spend money or fail because of the network."""
