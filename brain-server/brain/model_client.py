"""The one seam between the server and whichever model does the
understanding. Its only job is text -> raw text: it never executes anything
and never sees a validated intent - validation happens in schema.py after
this returns.

Which provider answers is chosen by the BRAIN_PROVIDER environment variable:
  anthropic (default) - Claude Haiku 5.5, see anthropic_client.py
  ollama              - the local model, see ollama_client.py

Providers are imported lazily so running one doesn't need the other's
package or credentials."""

import os

from brain.errors import ModelUnavailable

DEFAULT_PROVIDER = "anthropic"


def provider_name() -> str:
    return os.environ.get("BRAIN_PROVIDER", DEFAULT_PROVIDER).strip().lower() or DEFAULT_PROVIDER


def _provider():
    name = provider_name()
    if name == "anthropic":
        from brain import anthropic_client

        return anthropic_client
    if name == "ollama":
        from brain import ollama_client

        return ollama_client
    raise ModelUnavailable(f"unknown BRAIN_PROVIDER {name!r} (use anthropic or ollama)")


def call_model(text: str, now_iso: str) -> str:
    return _provider().call_model(text, now_iso)


def warm_up() -> None:
    _provider().warm_up()
