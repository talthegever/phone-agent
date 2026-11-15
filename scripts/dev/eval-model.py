"""Measure the configured model provider on a fixed set of commands: what it
understood, whether that matches what a person would expect, and how long
each call took. This is a measuring tool, not a test gate - the model's
judgment isn't unit-tested (CLAUDE.md decision 7); this is how to look at it.

Every command is resolved against one fixed "now" so relative times can be
checked exactly. Several cases are ones the local model got wrong in the
server logs ("in 20 minutes" becoming 80 minutes later).

Run from brain-server/ with its venv:
    .venv/Scripts/python.exe ../scripts/dev/eval-model.py
    .venv/Scripts/python.exe ../scripts/dev/eval-model.py --thinking disabled
    BRAIN_PROVIDER=ollama .venv/Scripts/python.exe ../scripts/dev/eval-model.py

With the default provider this makes one real, billed request per case
(about a hundredth of a cent each at list price).
"""

import argparse
import os
import statistics
import sys
import time
from datetime import datetime
from pathlib import Path

SERVER_DIR = Path(__file__).resolve().parents[2] / "brain-server"
sys.path.insert(0, str(SERVER_DIR))

from dotenv import load_dotenv  # noqa: E402

NOW = "2026-11-15T18:10:00+02:00"  # a Sunday

# (command, expected intent, expected slots). Slot values are compared
# case-insensitively; values that look like datetimes are compared as
# instants; phone numbers by their digits.
CASES = [
    ("open spotify", "OpenApp", {"app_name": "spotify"}),
    ("launch the camera", "OpenApp", {"app_name": "camera"}),
    ("close chrome", "CloseApp", {"app_name": "chrome"}),
    ("call mom", "Call", {"contact_name": "mom"}),
    ("call ביבי", "Call", {"contact_name": "ביבי"}),
    ("dial 054-555-1234", "Call", {"phone_number": "0545551234"}),
    ("remind me to take out the trash in 20 minutes", "CreateReminder", {"time": "2026-11-15T18:30:00+02:00"}),
    ("remind me to take out the trash in 10 minutes", "CreateReminder", {"time": "2026-11-15T18:20:00+02:00"}),
    ("set a reminder to call the bank at 9pm", "CreateReminder", {"time": "2026-11-15T21:00:00+02:00"}),
    ("remind me tomorrow at 8am to take my pills", "CreateReminder", {"time": "2026-11-16T08:00:00+02:00"}),
    ("add a dentist appointment tomorrow at 3pm", "CreateCalendarEvent", {"start_time": "2026-11-16T15:00:00+02:00"}),
    ("schedule lunch with dana on wednesday at noon", "CreateCalendarEvent", {"start_time": "2026-11-18T12:00:00+02:00"}),
    (
        "meeting with yossi tomorrow from 2pm to 3:30pm",
        "CreateCalendarEvent",
        {"start_time": "2026-11-16T14:00:00+02:00", "end_time": "2026-11-16T15:30:00+02:00"},
    ),
    ("please add to my calendar tomorrow morning", "Unknown", {}),
    ("asdkjf random gibberish blah", "Unknown", {}),
    ("what's the weather like", "Unknown", {}),
]

TIME_SLOTS = {"time", "start_time", "end_time"}


def _as_instant(value) -> datetime | None:
    if isinstance(value, str):
        try:
            value = datetime.fromisoformat(value)
        except ValueError:
            return None
    if not isinstance(value, datetime):
        return None
    if value.tzinfo is None:
        value = value.replace(tzinfo=datetime.fromisoformat(NOW).tzinfo)
    return value


def _slot_matches(name: str, expected: str, actual) -> bool:
    if actual is None:
        return False
    if name in TIME_SLOTS:
        return _as_instant(actual) == _as_instant(expected)
    if name == "phone_number":
        return "".join(c for c in str(actual) if c.isdigit()) == expected
    return expected.lower() in str(actual).lower()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--thinking",
        choices=["default", "disabled"],
        default="default",
        help="anthropic provider only: leave thinking at the model default, or turn it off",
    )
    args = parser.parse_args()

    # Windows consoles default to a legacy code page that can't print the
    # Hebrew test case.
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

    load_dotenv(SERVER_DIR / ".env")
    if args.thinking == "disabled":
        os.environ["BRAIN_ANTHROPIC_THINKING"] = "disabled"

    from brain.errors import ModelUnavailable
    from brain.model_client import call_model, provider_name
    from brain.schema import parse_model_output

    print(f"provider={provider_name()} thinking={args.thinking} now={NOW}\n")

    latencies: list[float] = []
    failures = 0
    for command, expected_intent, expected_slots in CASES:
        started = time.perf_counter()
        try:
            raw = call_model(command, NOW)
        except ModelUnavailable as e:
            print(f"STOPPED: model unavailable - {e}")
            return 2
        elapsed = time.perf_counter() - started
        latencies.append(elapsed)

        parsed = parse_model_output(raw)
        slots = parsed.slots.model_dump(exclude_none=True)
        ok = parsed.intent == expected_intent and all(
            _slot_matches(name, value, slots.get(name)) for name, value in expected_slots.items()
        )
        failures += not ok

        shown = {k: (v.isoformat() if isinstance(v, datetime) else v) for k, v in slots.items()}
        print(f"{'ok  ' if ok else 'FAIL'} {elapsed:5.2f}s  {command!r}")
        print(f"            -> {parsed.intent} {shown}")
        if not ok:
            print(f"            expected {expected_intent} {expected_slots}")
            print(f"            raw model output: {raw!r}")

    print(
        f"\n{len(CASES) - failures}/{len(CASES)} as expected | "
        f"latency median {statistics.median(latencies):.2f}s, "
        f"max {max(latencies):.2f}s, total {sum(latencies):.1f}s"
    )
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
