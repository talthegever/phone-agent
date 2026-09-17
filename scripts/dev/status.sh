#!/usr/bin/env bash
# Read-only snapshot of PhoneAgent's on-device/on-server state: adb
# connection, brain server reachability, the USB reverse tunnel, and every
# permission the v1 action set needs (runtime + the two special grants).
# Run this first whenever picking testing back up - nothing here changes
# state. See CLAUDE.md's MIUI gotchas section for why each check exists.

set -u

ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
PKG="com.phoneagent.app"

echo "=== adb device ==="
"$ADB" devices -l

echo
echo "=== brain server (http://127.0.0.1:8787/docs) ==="
code=$(curl -s -m 3 -o /dev/null -w "%{http_code}" http://127.0.0.1:8787/docs)
if [ "$code" = "200" ]; then
    echo "reachable (HTTP $code)"
else
    echo "NOT reachable (HTTP $code) - run start-server.sh"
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

echo
echo "=== accessibility (needed for CloseApp) ==="
master=$("$ADB" shell settings get secure accessibility_enabled)
echo "master toggle (accessibility_enabled): $master"
if [ "$master" != "1" ]; then
    echo "  ^ OFF. MIUI silently flips this to 0 if the app is force-stopped -"
    echo "    it does NOT self-heal. Re-enable by hand: Settings > Accessibility >"
    echo "    PhoneAgent, toggle off then on."
fi
services=$("$ADB" shell settings get secure enabled_accessibility_services)
echo "enabled_accessibility_services: $services"
if ! echo "$services" | grep -q "$PKG/$PKG.accessibility.CloseAppAccessibilityService"; then
    echo "  ^ PhoneAgent's service is NOT in this list - enable it under"
    echo "    Settings > Accessibility > PhoneAgent."
fi
