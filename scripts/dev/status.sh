#!/usr/bin/env bash
# Read-only snapshot of PhoneAgent's on-device/on-server state: adb
# connection, brain server reachability and model credentials, the USB
# reverse tunnel, and every permission the v1 action set needs (runtime +
# the exact-alarm special grant).
# Run this first whenever picking testing back up - nothing here changes
# state. See CLAUDE.md's MIUI gotchas section for why each check exists.

set -u

ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
PKG="com.phoneagent.app"

echo "=== adb device ==="
"$ADB" devices -l

echo
echo "=== brain server (http://127.0.0.1:8787/health) ==="
health=$(curl -s -m 3 http://127.0.0.1:8787/health)
if [ -n "$health" ]; then
    echo "reachable: $health"
else
    echo "NOT reachable - run start-server.sh"
fi

echo
echo "=== model credentials (brain-server/.env) ==="
ENV_FILE="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)/brain-server/.env"
# Reports presence only - the key itself is never printed.
if [ -f "$ENV_FILE" ] && grep -q -E '^ANTHROPIC_API_KEY=.+' "$ENV_FILE"; then
    echo "ANTHROPIC_API_KEY is set"
else
    echo "ANTHROPIC_API_KEY is NOT set - copy .env.example to .env and fill it in"
    echo "  (not needed when BRAIN_PROVIDER=ollama)"
fi

echo
echo "=== adb reverse tunnel (phone -> 127.0.0.1:8787 over USB) ==="
reverse=$("$ADB" reverse --list 2>&1)
if echo "$reverse" | grep -q "tcp:8787 tcp:8787"; then
    echo "active"
else
    echo "NOT active - run: \"\$ADB\" reverse tcp:8787 tcp:8787 (or re-run build-install.sh)"
fi

echo
echo "=== runtime permissions (RECORD_AUDIO, CONTACTS, CALENDAR x2, POST_NOTIFICATIONS) ==="
"$ADB" shell dumpsys package "$PKG" | grep -A 10 "runtime permissions"

echo
echo "=== exact-alarm special permission (needed for CreateReminder) ==="
"$ADB" shell cmd appops get "$PKG" SCHEDULE_EXACT_ALARM

# CloseApp is deferred (it answers "not supported yet"), so there is no
# accessibility service to check any more - see CLAUDE.md.
