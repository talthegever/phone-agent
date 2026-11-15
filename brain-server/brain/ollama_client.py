"""The local Ollama provider (select with BRAIN_PROVIDER=ollama). Text ->
raw text only: it never executes anything and never sees a validated
intent - validation happens in schema.py after this returns.

Kept as-is from before the hosted API became the default. Its latency on
this machine is an open problem - see CLAUDE.md."""

import ollama

from brain.prompt import SYSTEM_PROMPT, build_user_message

MODEL_NAME = "qwen2.5:3b-instruct"

# Keep the model resident in Ollama between requests so only the very first
# call after server startup (handled by warm_up()) pays the disk-load cost.
KEEP_ALIVE = "30m"


def call_model(text: str, now_iso: str) -> str:
    response = ollama.chat(
        model=MODEL_NAME,
        messages=[
            {"role": "system", "content": SYSTEM_PROMPT},
            {"role": "user", "content": build_user_message(text, now_iso)},
        ],
        format="json",
        options={"temperature": 0},
        keep_alive=KEEP_ALIVE,
    )
    return response["message"]["content"]


def warm_up() -> None:
    """Force Ollama to load MODEL_NAME into memory now, at server startup,
    instead of on the user's first real command (a cold load can take well
    over a minute and blows past the phone's request timeout)."""
    call_model("open camera", now_iso="2026-01-01T00:00:00+00:00")
