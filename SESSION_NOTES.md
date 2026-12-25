# PhoneAgent — session notes

**Read `CLAUDE.md` first** — it has the load-bearing decisions and why. This
file is the log of what is actually built and verified versus not. It goes
stale; check before trusting it.

## START HERE — agreed direction as of 2026-12-23

This section is the handoff. Everything below it is the older log.

### Where things stand
- **Stage 1 is built, and stage 2 is being tried on the phone.** Both are in
  `main` and on GitHub since 2026-12-25.
- The 1.4.0 APK the user has calls itself `0bb9ab0`. That commit was replaced by
  `fdcd0f3` before the push, to take real contact names out of the tests; the
  app's code is the same.
- Run 2026-12-25, with the log and the reboot fix added: server `pytest` 59
  passed (1 live test deselected), Android 147 JVM tests passed,
  `assembleDebug` OK. `lintDebug` reports 2 errors, both older than this work
  (`AppResolver`, guarded by a version check; an exact-alarm permission).
- Build `84d49e1` was installed on the phone on 2026-12-25; what its first log
  showed is under stage 2.
- Common commands need no server now. Anything the rules don't match still
  gets no answer out of the box: the server defaults to
  `BRAIN_PROVIDER=anthropic` with no key and answers 503.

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
**Stage 1: rules on the phone, plus two bugs. BUILT 2026-12-23.**
What it does and why is in `CLAUDE.md` decision 8; the exact sentences are the
tables in the `PhoneRules*Test` classes.
- Log lines now say `understood (phone)` or `understood (server)`.
- With no server and no matching rule the app says so and asks again (at most
  2 voice retries), as for any command it didn't understand.
- Reminders get a unique, persisted id, so the same title twice is two
  reminders. An event whose end isn't after its start is refused with the
  reason. Both were found by reading the code and never reproduced on the
  phone.
- Results show the time as `Sun 15 Nov, 18:30`.
- Server tests log to a temporary directory.

Known limits, on purpose (all of these go to the server):
- "tonight", "in the morning", dates ("on the 5th"), days or weeks from now,
  repeating reminders, "from 2 to 3pm", today's own weekday name.
- "tomorrow at 10:30" (no am/pm), "remind me to call mom 9pm" (no "at"),
  "set a reminder for dinner at 7pm", "can you open spotify", "put a meeting".
- An event said as "from 3pm to 2pm": the phone treats it as misheard, so the
  "ends before it starts" reason appears only for the server's answers.
- Reminder and event titles with "before", "after" or "until" ("take my pills
  after dinner at 8pm"), and most titles that mention another time.
- "call the bank", "call my mom", and names with words such as "at" or "on".

Added 2026-12-25: "add lunch with dana at 1", said in the evening, asks "1 AM or
1 PM?" instead of taking 1 at night (`CLAUDE.md` decision 8). The question is
text in the log, not spoken: the app has no TTS. "tomorrow at 8" could use the
same question later; today it still goes to the server.

**Stage 2: phone check-through and reminders after reboot. IN PROGRESS
(2026-12-25).** The user doesn't want a debugging connection for this, so:
- `scripts/dev/build-apk.sh` puts an APK in `dist/` (gitignored), named after
  its version and commit. The user moves it to the phone and installs it by hand.
- The app keeps a detailed log on disk and has a **Report** button: an optional
  note, then "Send file" (share sheet) or "Copy text" (last 200 lines). The
  user sends that here. It starts with the build, the phone, and the settings
  that usually break things, then the log: every microphone result with its
  alternatives, who understood, which app or contact matched (or the closest
  ones), alarms set and fired with their delay, crashes.
- Reminders are stored and set again after a reboot, an app update, or opening
  the app (`reminder/BootReceiver`, `PendingReminders`). One that is 5 minutes
  late or more says "Missed reminder" with its due time. **MIUI delivers the
  reboot only with "Autostart" on for the app**; without it they come back when
  the app is next opened.

First log from the phone (2026-12-25, build `84d49e1`, Android 15, HyperOS 2):
- Works: typed "open chrome"; a spoken event ("tomorrow at 3:00 p.m."); the
  am-or-pm question by voice, including the mic re-opening ("add lunch at 1:00"
  -> "a.m."); setting a reminder by voice; sending the log.
- Recognition writes "3:00 p.m.", "1:00", and "a.m." for a lone "AM". With the
  `en-US` pin and a Hebrew phone, all the transcripts were English.
- The user then confirmed that the reminder's notification arrived.
- Failed: "remind me remind me to test in 2 minutes" (the user did say it twice).

Built after it, on the user's request (1.2):
- Repeats are taken out when the sentence as heard doesn't work
  (`rules/Repeats`, `CLAUDE.md` decision 8).
- Reminders are alarms in the Clock app (`CLAUDE.md` decision 9).

Second log (2026-12-25, 1.2, `425a4a2`):
- Works: HyperOS's Clock app takes the alarm, and it shows as the phone's next
  alarm within 0.3 s; a repeated "remind me"; "open chrome chrome" by its second
  reading; a reminder for Monday stays PhoneAgent's own (still to ring);
  "close chrome" refuses; "p.m." as a reply; silence gives up after two repeats.
- An alarm asked for while an earlier one waits can't be checked, as expected.
- The user: after a sentence it doesn't understand, the wait to speak again is far
  too short. Silence gets 5 s, but any short sound ended the turn after about 1 s
  (error 7). Now at least 4 s (`speech/Patience`).
- Reopening the mic right after an error failed with "disconnected" and used up
  one of the question's repeats. Now it is reopened after a short delay.
- "add lunch at 1" came back twice as "at lunch at 1:00". Now read as "add".
- Contacts saved in Hebrew couldn't be called: "call Abba" and "call Emma" (אבא,
  אמא) matched nobody. Fixed in 1.4.0 (`CLAUDE.md` decision 10).
- The user confirmed that the Clock app's alarms rang.
- "open chrome chrome" was once heard as "open home" and opened Smart Home.

1.3.0 has those fixes, the version on the main screen, and the app's own icon
(`docs/app-icon.png`; also a one-colour one for themed icons and the status bar).
The user skipped it: **1.4.0 adds Hebrew contacts and a list to choose from when
several fit, and holds both. Not tried on the phone yet.**

On-phone list, then the rest of "NOT verified yet", step 3:
- Clear the server address in Settings first: an old `127.0.0.1` works only over
  USB.
- With no server set in Settings, typed then spoken: "open chrome", "close
  chrome" (refusal, no re-listen), "call" + a contact, "remind me to test in 2
  minutes", "remind me to test at 6", "add a dentist appointment tomorrow at
  3pm" (check the event in the calendar app).
- "remind me to test in 2 minutes": an alarm in the Clock app that rings. The
  same with an earlier alarm already set, and two in a row.
- A reminder more than 24 hours ahead: PhoneAgent's own, listed under "reminders
  waiting" in the report.
- "remind me remind me to test in 2 minutes", "open chrome chrome".
- Gibberish by voice with no server: re-listens, stops after 2.
- After 1 PM, "add lunch at 1" by voice: asks "1 AM or 1 PM?" and re-listens.
  Try "PM", "1 PM", silence, and an unclear reply (repeats twice, then "nothing
  was added"). Watch what recognition writes for a lone "AM" or "PM".
  `SpeechModule` now closes the recognizer before its callback, because
  the question re-listens straight away; check that it really does.
- Watch what speech recognition really writes for times ("6 p.m.", "6:00 PM",
  "ten to six"). Sentences the rules should have caught go into the tests.

- Restarting the phone matters now only for a reminder more than 24 hours ahead,
  with Autostart on. The user considers it not critical.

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
   refusal, no re-listen); server stopped and bad key (clear error; use a
   sentence no rule matches, such as "what's the weather like").
   Watch for: system apps with Hebrew labels not matching English names
   (`AppResolver`), and whether the `en-US` pin changes the transcripts.
4. Daily use without USB: PC's LAN IP in the app's Settings + a Windows
   Firewall inbound rule for TCP 8787.

### Known gaps, deliberately not addressed
- Rotating the phone or leaving the screen for good while a command is waiting
  for the server drops that command silently (it runs in the Activity's scope).
  An open am/pm question is lost the same way.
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
