#!/usr/bin/env bash
# Start the brain server in the background, unless it's already up. Checks
# /docs rather than trusting a resident python process, because the PC
# sleeping can kill uvicorn's listening socket while the process itself
# stays resident (seen this session after a ~9.5h gap - Get-Process showed
# it alive, but the port was dead). No --reload: keeps this to one plain
# process instead of the reloader's parent/child pair.

set -u

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SERVER_DIR="$PROJECT_DIR/brain-server"
LOG_FILE="/tmp/brain-server.log"

code=$(curl -s -m 3 -o /dev/null -w "%{http_code}" http://127.0.0.1:8787/docs 2>/dev/null)
if [ "$code" = "200" ]; then
    echo "PhoneAgent: brain server already up (HTTP 200)."
    exit 0
fi

echo "PhoneAgent: starting brain server (takes ~15-30s to come up; with BRAIN_PROVIDER=ollama a cold model load can take ~60-100s)..."
( cd "$SERVER_DIR" && nohup .venv/Scripts/python.exe -m uvicorn brain.main:app --host 0.0.0.0 --port 8787 > "$LOG_FILE" 2>&1 & )

i=0
until curl -s -m 2 -o /dev/null -w "%{http_code}" http://127.0.0.1:8787/docs 2>/dev/null | grep -q 200; do
    i=$((i + 1))
    if [ "$i" -ge 30 ]; then
        echo "PhoneAgent: TIMEOUT after $((i * 3))s waiting for the server. Check $LOG_FILE."
        exit 1
    fi
    sleep 3
done

echo "PhoneAgent: server is up. Warm-up log:"
tail -10 "$LOG_FILE"
