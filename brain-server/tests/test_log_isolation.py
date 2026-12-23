import uuid
from pathlib import Path
from unittest.mock import patch

from fastapi.testclient import TestClient

from brain import logging_config
from brain.main import app

# Worked out from the module's own location, so redirecting LOG_FILE can't
# also move what these tests compare against.
REAL_LOG = Path(logging_config.__file__).resolve().parent.parent / "logs" / "server.log"


def test_commands_sent_by_tests_do_not_reach_the_real_log():
    marker = f"log-isolation-{uuid.uuid4()}"

    with patch("brain.main.call_model", return_value='{"intent": "Unknown", "slots": {}}'):
        TestClient(app).post("/parse-intent", json={"text": marker})

    assert not REAL_LOG.exists() or marker not in REAL_LOG.read_text(encoding="utf-8")


def test_the_log_path_is_redirected_for_the_whole_test_run():
    assert logging_config.LOG_FILE != REAL_LOG
    assert logging_config.LOG_DIR != REAL_LOG.parent
