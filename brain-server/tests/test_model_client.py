from unittest.mock import patch

import pytest

from brain import model_client
from brain.errors import ModelUnavailable


def test_default_provider_is_anthropic(monkeypatch):
    monkeypatch.delenv("BRAIN_PROVIDER", raising=False)
    assert model_client.provider_name() == "anthropic"


def test_provider_name_is_normalised(monkeypatch):
    monkeypatch.setenv("BRAIN_PROVIDER", "  Ollama ")
    assert model_client.provider_name() == "ollama"


def test_blank_provider_falls_back_to_default(monkeypatch):
    monkeypatch.setenv("BRAIN_PROVIDER", "")
    assert model_client.provider_name() == "anthropic"


@patch("brain.anthropic_client.call_model", return_value="from-anthropic")
def test_call_model_dispatches_to_anthropic(mock_call, monkeypatch):
    monkeypatch.setenv("BRAIN_PROVIDER", "anthropic")

    assert model_client.call_model("open camera", "2026-01-01T00:00:00+00:00") == "from-anthropic"
    mock_call.assert_called_once_with("open camera", "2026-01-01T00:00:00+00:00")


@patch("brain.ollama_client.call_model", return_value="from-ollama")
def test_call_model_dispatches_to_ollama(mock_call, monkeypatch):
    monkeypatch.setenv("BRAIN_PROVIDER", "ollama")

    assert model_client.call_model("open camera", "2026-01-01T00:00:00+00:00") == "from-ollama"
    mock_call.assert_called_once_with("open camera", "2026-01-01T00:00:00+00:00")


@patch("brain.ollama_client.warm_up")
def test_warm_up_dispatches_to_the_selected_provider(mock_warm_up, monkeypatch):
    monkeypatch.setenv("BRAIN_PROVIDER", "ollama")

    model_client.warm_up()

    mock_warm_up.assert_called_once_with()


def test_unknown_provider_is_reported_not_guessed(monkeypatch):
    monkeypatch.setenv("BRAIN_PROVIDER", "gpt")

    with pytest.raises(ModelUnavailable, match="gpt"):
        model_client.call_model("open camera", "2026-01-01T00:00:00+00:00")
