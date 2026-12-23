import logging
import shutil
import tempfile
from pathlib import Path

from brain import logging_config

# brain.main configures logging when it is imported, so the redirect has to
# happen here, at module level: pytest imports conftest before any test module.
_log_dir = Path(tempfile.mkdtemp(prefix="phoneagent-test-logs-"))
logging_config.LOG_DIR = _log_dir
logging_config.LOG_FILE = _log_dir / "server.log"


def pytest_unconfigure(config):
    # Windows cannot delete an open file, so close the handlers first.
    logger = logging.getLogger("brain")
    for handler in list(logger.handlers):
        handler.close()
        logger.removeHandler(handler)
    shutil.rmtree(_log_dir)
