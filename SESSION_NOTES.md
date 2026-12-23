# PhoneAgent — session notes

**Read `CLAUDE.md` first** — it has the load-bearing decisions and why. This
file is the log of what is actually built and verified versus not. It goes
stale; check before trusting it.

## START HERE — agreed direction as of 2026-12-23

This section is the handoff. Everything below it is the older log.

### Where things stand
- Repo clean, pushed to the private GitHub repo `talthegever/phone-agent`
  (split from the monorepo 2026-12-13/14). `gh` is signed in; push works.
- Re-run 2026-12-23: server `pytest` 57 passed (1 live test deselected),
  Android 40 JVM tests passed, `assembleDebug` OK. No real model or phone is
  in those numbers.
- Nothing from the 2026-11-15/16 work has been installed on the phone.
- The server still defaults to `BRAIN_PROVIDER=anthropic` with no key, so it
  answers every command 503. **Out of the box nothing is understood.**

### What the user decided (2026-12-23)
- The agent must work away from home and with the PC off. Hosting the server
  elsewhere (a VM, or a friend's always-on desktop) is acceptable.
- Message content may be sent to Claude when needed.
- No strict priority between features; work stage by stage toward a complete
  agent.
- Architecture agreed: fixed rules on the phone first, Claude as the fallback
  (`CLAUDE.md` decision 8). Start with the rules.
- Process: `superpowers:writing-plans`, then
  `superpowers:subagent-driven-development`.

### Stages
**Stage 1: rules on the phone, plus two bugs. NEXT; no plan written yet.**

A pure Kotlin parser, `(text, now) -> ActionIntent?`, tried before the
server. `null` means "no rule matched, ask the server".
- It runs before `MainActivity`'s "server not configured" check, so simple
  commands work with no server at all.
- It covers all five actions. "close X" still ends in decision 5b's honest
  refusal.
- **Match the whole sentence or return `null`.** Never act on part of a
  command. Things that must return `null`: two commands joined together
  ("call mom and open spotify"), "call me an uber", a reminder or event with
  no time, any unrecognised time wording.
- Only "open"/"launch" open apps. "start" is too ambiguous ("start a timer").
- Times are computed in Kotlin from `now`: "in 20 minutes", "in an hour",
  "at 9pm", "tomorrow at 8am", weekday + time, "from 2pm to 3:30pm". Accept
  what speech recognition writes ("6 p.m.", "6:00 PM").
- Default, not explicitly confirmed by the user: a bare "at 6" today means
  the next 6 o'clock to come, and the result line shows the chosen time. A
  bare hour on another day ("tomorrow at 8") goes to the server.
- The log line should show whether the phone or the server understood it.
- Test-first, plain JVM tests. The phrases in `scripts/dev/eval-model.py` are
  a starting set; add negatives.

Bugs found by reading the code (not reproduced on the phone):
- `ReminderScheduler` uses `title.hashCode()` as the alarm and notification
  id, so a second reminder with the same title replaces the first. Needs a
  unique id per reminder.
- A calendar event whose end is not after its start is not checked. It was
  understood, so it should be a `Failure` with a reason (decision 2).

Small cleanup in the same stage: server tests write into the real
`brain-server/logs/server.log`; `design.txt` needs the new flow.

**Stage 2: phone check-through and reminders after reboot.** Install and run
the on-phone list under "NOT verified yet", step 3. Reminders are lost on
reboot: `RECEIVE_BOOT_COMPLETED` is declared but nothing re-schedules them.
Needs the user and the phone.

**Stage 3: the `claude -p` provider**, `brain/claude_cli_client.py` behind
`brain/model_client.py`, as **one long-lived process**. Measured 2026-12-23
on this PC, CLI v2.1.331, Haiku, effort low, 4-5 phrases per mode, model step
only (no speech recognition or network). All answers were correct,
including "in 20 minutes":

| Mode | Seconds per command |
|---|---|
| New process per command | 5.2-7.0 (the API itself was 0.8-2.0) |
| One long-lived process | 2.5-4.9 |

- Flags used: `-p --model haiku --effort low --tools ""
  --no-session-persistence --strict-mcp-config --setting-sources ""
  --system-prompt-file <file>`, plus `--input-format stream-json
  --output-format stream-json --verbose` for the long-lived mode. The prompt
  went in by file to avoid quoting problems in the Windows `.cmd` shim.
- `--json-schema` was not tried. `schema.py` still validates (decision 1).
- **Do not use `--bare`:** it only accepts `ANTHROPIC_API_KEY`, never the
  subscription login.
- The long-lived process keeps earlier commands in its context, so it needs
  periodic recycling, and a restart if it dies.
- Anthropic's help article 15036540 said on 2026-12-23 that a planned separate
  credit for `claude -p` is paused and usage counts against the normal plan
  limits. That page has been changing; re-check before building.
- Still open: a full `eval-model.py` run, and whether the terms cover this
  use on a hosted machine.

**Stage 4: reachable from anywhere.** Choose the host with the user. To weigh:
- The server has no authentication. Add it before it leaves the home LAN.
- A private network such as Tailscale avoids opening a port to the internet.
- The Claude login lives on whichever machine runs the CLI, so on a friend's
  desktop that friend could use it. A VM avoids that but may cost money: lead
  with free options.

**Stage 5: messages, the original motivation.** Read them from notifications
(`NotificationListenerService`) before trying screen reading, with spoken
answers (TTS).

**Later:** launch as the phone's default assistant by long-press (untested on
HyperOS), CloseApp, screen reading, wake word, direct dialling.

## State as of 2026-11-15

### Update 2026-11-16 — paid API declined, model choice is open again
The user does not want to pay for API usage and asked to leave it for now.
No Anthropic key will be created, so step 1 under "NOT verified yet" is **on
hold**. Next decision: a provider with a free API tier, or making the local
model usable — nothing researched yet. See the status note in `CLAUDE.md`
decision 4. To run today: `BRAIN_PROVIDER=ollama` in `brain-server/.env`.

### Decided this session
- Understanding moves to a hosted API, **Claude Haiku 5.5**. The PC brain
  server stays; the local Ollama model stays selectable (`BRAIN_PROVIDER=ollama`)
  and its latency problem is parked, not solved.
- **CloseApp is deferred**: recognised, answers "Closing apps isn't supported yet."

### Built this session
**brain-server**
- `brain/model_client.py` is now a provider seam; `anthropic_client.py`
  (default) and `ollama_client.py` (the old code, moved) sit behind it.
  `prompt.py` holds the shared prompt, `errors.py` the `ModelUnavailable` error.
- `/parse-intent` accepts the phone's clock (`now`) and resolves relative
  times against it; a model-provider failure is a 503 with a short reason.
- `brain-server/.env` (gitignored) holds `ANTHROPIC_API_KEY`; `.env.example`
  shows the format. `requirements.txt` no longer lists Whisper.
- `scripts/dev/eval-model.py` measures accuracy and latency on 16 fixed phrases.

**android-app** (commit `1b1a794`)
- CloseApp no longer reports a false success; its permissions are gone.
- Speech recognizer pinned to `en-US`; a second mic tap no longer leaks a recognizer.
- Calendar events go to a writable calendar, primary first.
- A reminder/event time already in the past is reported, not fired immediately.
- The phone sends its clock with each command and shows the server's error reason.

### Verified
- Android: `testDebugUnitTest` 40 passed (31 before + 9 new), `assembleDebug` OK.
- Server: `pytest` 57 passed, 1 deselected (the live test), with
  `anthropic` 2.8.0 installed. All mocked — no real API call is in that number.
- Real server process with no key (2026-11-16): `/health` reports the
  provider; `/parse-intent` answers 503 `{"detail": "no Anthropic API key
  configured on the server"}`. `eval-model.py` with no key stops cleanly
  without sending anything.
- **Measured: the server takes 15–28s to start** with the hosted provider.
  It is the `anthropic` package import (2,800+ files), paid once at startup
  inside warm-up; requests after that are not affected. `--reload` pays it
  again on every code change.
- Checked against Anthropic's structured-outputs docs (2026-11-16), not
  against the live API: `anyOf`, `const`, `format: date-time`, an object with
  empty `properties` (the `Unknown` slots) and non-object roots are all
  documented as supported; thinking is compatible with a JSON schema; on
  Haiku 5.5 `thinking: disabled` is accepted at effort `low`. The docs do not
  say explicitly whether `anyOf` may be the **root** — that is the one
  remaining question for the first live call.

### NOT verified yet — do these next, in order
1. **Paste an API key into `brain-server/.env`** (the file exists, blank,
   gitignored), then run `pytest -m live` and
   `scripts/dev/eval-model.py` (default, then `--thinking disabled`).
   **No request has been made to the Anthropic API from this project yet.**
   Unknowns this will settle: whether the API accepts `INTENT_SCHEMA` with
   `anyOf` at the root, the real latency, and whether relative
   times come back right. Record the numbers in `CLAUDE.md` decision 4.
2. **Push: done 2026-12-14.**
3. **On the phone** (nothing from this session has been installed on it):
   `scripts/dev/build-install.sh`, then typed and spoken:
   open chrome / camera / settings; call a contact and a number; add a
   calendar event; a 2-minute reminder (also with the app swiped away);
   gibberish by voice (re-listen, stops after 2); "close chrome" (honest
   refusal, no re-listen); server stopped and bad key (clear error).
   Watch for: system apps with Hebrew labels not matching English names
   (`AppResolver`), and whether the `en-US` pin changes the transcripts.
4. Daily use without USB: PC's LAN IP in the app's Settings + a Windows
   Firewall inbound rule for TCP 8787.

### Known gaps, deliberately not addressed
- Reminders don't survive a reboot (`RECEIVE_BOOT_COMPLETED` is declared but
  nothing re-schedules them).
- The brain server has no authentication; anything on the LAN can use it.
- The pre-push hook (`scripts/hooks/pre-push`) is still not activated — it
  needs `git config core.hooksPath scripts/hooks`.
- v2 backlog unchanged (`design.txt` section 13): screen/notification reading
  (the original motivation), wake word, TTS, direct dial.

## Environment
- Start the server: `scripts/dev/start-server.sh`, or from `brain-server/`
  `.venv/Scripts/python.exe -m uvicorn brain.main:app --host 0.0.0.0 --port 8787`.
- `scripts/dev/status.sh` is a read-only snapshot of adb, server, credentials
  and permissions.
- RAM is tight (16GB). With the hosted provider Ollama can stay stopped;
  `./gradlew.bat --stop` frees the Gradle daemon.
- `gh` is signed in and set up for git, so `git push` works.

## History (2026-09-08 to 2026-09-17)
- `ea6184b` v1 app + server; `57e34e3` tests + pre-push hook.
- Server-side Whisper STT plus a language setting and a "switch language?"
  dialog were built, verified, and **reverted** on 2026-09-11: ~24s per
  command. Recoverable from git history around that date.
- `d3a1f13` swapped `qwen2.5:7b-instruct` for `3b` hoping for speed;
  measured, no meaningful difference (no GPU).
- 2026-09-14: commands for Call, Calendar and Reminder reached the server
  from the phone; what happened on the phone was not recorded.
- `39e0ad9` (2026-09-17, a work-in-progress snapshot): removed the CloseApp
  accessibility service, added a `forceStopPackage` probe that always
  reported success, narrowed the re-listen rule to "not understood" only,
  and added `scripts/dev/`. The probe's on-device result was not recorded.
