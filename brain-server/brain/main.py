import os
import time
from datetime import datetime, timezone
from pathlib import Path

from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel

from brain.errors import ModelUnavailable
from brain.logging_config import configure_logging
from brain.model_client import call_model, provider_name, warm_up
from brain.schema import ParsedIntent, parse_model_output

# brain-server/.env holds ANTHROPIC_API_KEY (and optionally BRAIN_PROVIDER).
# It is gitignored; real environment variables win over it.
load_dotenv(Path(__file__).resolve().parent.parent / ".env")

logger = configure_logging()
app = FastAPI()


@app.on_event("startup")
def _warm_up_model() -> None:
    provider = provider_name()
    logger.info("model provider: %s", provider)
    if provider == "anthropic" and not os.environ.get("ANTHROPIC_API_KEY"):
        logger.warning("ANTHROPIC_API_KEY is not set - put it in brain-server/.env")

    started = time.perf_counter()
    try:
        warm_up()
        logger.info("model warm-up done in %.1fs", time.perf_counter() - started)
    except Exception:
        logger.exception("model warm-up failed")


class ParseRequest(BaseModel):
    text: str
    # The phone's own clock, ISO 8601 with a UTC offset. It is what relative
    # times ("in 20 minutes") should be resolved against - the user is where
    # the phone is, not necessarily where this server is.
    now: str | None = None


def _resolve_now(client_now: str | None) -> str:
    if client_now:
        try:
            parsed = datetime.fromisoformat(client_now)
            if parsed.tzinfo is not None:
                return parsed.replace(microsecond=0).isoformat()
        except ValueError:
            pass
        logger.warning("ignoring unusable client now=%r, using server clock", client_now)
    return datetime.now(timezone.utc).astimezone().replace(microsecond=0).isoformat()


@app.post("/parse-intent")
def parse_intent(request: ParseRequest) -> ParsedIntent:
    now_iso = _resolve_now(request.now)
    logger.info("request text=%r now=%s", request.text, now_iso)

    started = time.perf_counter()
    try:
        raw = call_model(request.text, now_iso)
    except ModelUnavailable as e:
        logger.error("model unavailable: %s", e)
        raise HTTPException(status_code=503, detail=str(e)) from e
    except Exception as e:
        logger.exception("model call failed")
        raise HTTPException(status_code=503, detail="model call failed - see the server log") from e
    elapsed = time.perf_counter() - started
    parsed = parse_model_output(raw)

    logger.info("response raw=%r parsed=%s elapsed=%.2fs", raw, parsed.model_dump(), elapsed)
    return parsed


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "provider": provider_name()}
