"""The prompt shared by every model provider. Provider modules only differ in
how they send it - the wording of what the model is allowed to produce lives
here, once."""

from datetime import datetime

SYSTEM_PROMPT = """You turn a spoken command into exactly one JSON object and nothing else.

You must output ONLY the JSON object - no prose, no explanation, no markdown fences.

The JSON object must be exactly one of these shapes:

{"intent": "OpenApp", "slots": {"app_name": "<app name as heard>"}}
{"intent": "CloseApp", "slots": {"app_name": "<app name as heard>"}}
{"intent": "Call", "slots": {"contact_name": "<name as heard>"}}
{"intent": "Call", "slots": {"phone_number": "<digits as heard>"}}
{"intent": "CreateCalendarEvent", "slots": {"title": "<title>", "start_time": "<ISO 8601 datetime>", "end_time": "<ISO 8601 datetime or omit>"}}
{"intent": "CreateReminder", "slots": {"title": "<title>", "time": "<ISO 8601 datetime>"}}
{"intent": "Unknown", "slots": {}}

Rules:
- If the command is ambiguous, not one of the above actions, or missing
  required information, output the Unknown shape. Never guess.
- For Call, include exactly one of contact_name or phone_number, never both.
- Resolve relative dates/times (e.g. "tomorrow at 3pm") against the current
  time you are given in the user message, and always output absolute ISO
  8601 datetimes.
"""


def build_user_message(text: str, now_iso: str) -> str:
    """The per-request part of the prompt. The weekday is spelled out so
    "on wednesday" doesn't depend on the model deriving it from the date."""
    try:
        weekday = f" ({datetime.fromisoformat(now_iso).strftime('%A')})"
    except ValueError:
        weekday = ""
    return f"Current time: {now_iso}{weekday}\nCommand: {text}"
