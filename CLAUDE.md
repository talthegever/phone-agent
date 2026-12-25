# CLAUDE.md — PhoneAgent

Read this before proposing changes. It records **why** things are the way they
are, so settled decisions don't get re-litigated and reverted work doesn't get
rebuilt.

Companion docs:
- `design.txt` — the intended architecture (what the system *is*).
- `SESSION_NOTES.md` — what's actually built and tested vs. not (current state).

## What this project is

A local, private Siri/Bixby alternative for the user's **Poco X6 Pro (MIUI/
HyperOS)**. Two halves:

- **`android-app/`** (Kotlin) — owns the mic, the UI, and *all execution*.
- **`brain-server/`** (Python/FastAPI on the user's PC) — owns *understanding
  only*, for what the phone's own rules don't match (decision 8). Since 2026-11-15 the model is a hosted one (Claude Haiku 5.5, see
  decision 4); the original local Ollama model is still there behind a switch.

The original motivation was reading messages off the screen. That's **v2** —
v1 deliberately ships a small fixed action set first.

---

## Load-bearing decisions (do not silently reverse)

### 1. The AI understands; it never decides what runs
This is the core constraint the user set, and everything else follows from it.
The model's only job is text → one of 6 fixed intents. Execution is a
`when` dispatch over a Kotlin **sealed class**, one fixed function per intent,
each calling one specific Android API.

Enforced in three places on purpose (belt *and* suspenders):
1. Server-side Pydantic validation coerces anything non-conforming → `Unknown`.
2. `IntentMapper` on the phone re-validates rather than trusting the server.
3. The sealed class makes "some other action" a compile error.

The phone's own rules (decision 8) skip 1 and 2, which guard against model
output: they are fixed code and build the sealed class directly.

**Never** add a freeform/passthrough intent, let the model emit a package name
or phone number directly, or build an action dynamically from model output.
Slot values are raw text (`"spotify"`); resolving that to a real package or
contact happens **on-device** in `AppResolver`/`ContactResolver`.

The hosted provider also sends a JSON schema with the request
(`INTENT_SCHEMA` in `anthropic_client.py`). That narrows what the model can
emit, but it is **not** one of the three gates and must not replace any of
them — `schema.py` still decides.

### 2. Not understood → ask again; understood but failed → say why and stop
When a command was **not understood** — the model returned `Unknown`, the
server couldn't be reached, or no rule matched and no server is configured —
the app says "could you say that again?" and, if
the command was spoken, re-opens the mic, capped at 2 retries so an unreachable
server can't loop forever. Added because the user watched a misunderstood
command get silently dropped.

When the command **was** understood but execution failed (no matching app or
contact, missing permission, a time already in the past, an event that ends
before it starts, CloseApp), the app shows the reason and stops. Repeating the
same sentence wouldn't change the outcome, so it doesn't re-open the mic. Both rules are fixed and deterministic;
neither is the model guessing. Nothing is ever silently dropped.

One case sits between them: an event that is clear except for am or pm. The
phone asks "1 AM or 1 PM?" (decision 8) and re-opens the mic for a spoken
command. An unclear reply or silence repeats the question, at most twice, and
then the app says nothing was added.

### 3. Android's `SpeechRecognizer`, not Whisper — speed over multilingual
**A full server-side faster-whisper pipeline was built, verified working, and
then reverted on 2026-09-11.** Don't rebuild it without new information.

- Why it was built: Android's STT mangled the user's Hebrew (real observed
  output: `"??? ???? ????? and alarm in one hour ahead"`).
- Why it was reverted: it pushed a voice command to **~24s** (13s transcribe +
  11s parse), plus an **8-minute** first-run model warm-up. Asked directly, the
  user chose speed and English-only.
- Recoverable from git history (~2026-09-11) if Hebrew becomes a priority.
- Also built and reverted with it: a per-language setting + a "you're speaking
  a different language than configured, switch?" dialog. Same fate, same reason.

### 4. Understanding runs on a hosted API; the local model is parked, not fixed
> **Status 2026-11-16: on hold — the user declined to pay for API usage.**
> When it came to creating a key they said no to extra cost and asked to leave
> it; they want a free option instead (not yet chosen or researched). The
> Anthropic path below is written and mock-tested but has **never made a real
> request**. Don't ask for an Anthropic key again unless they raise it. Until
> a free provider is picked, the server only understands commands with
> `BRAIN_PROVIDER=ollama` set in `brain-server/.env`; the default
> (`anthropic`, no key) answers 503. A chat website subscription is not an
> API and can't be used here.
>
> **Update 2026-11-17: the chosen direction is the Claude Code CLI**
> (`claude -p` as a subprocess, Haiku at low effort), which runs on the
> user's existing Claude subscription with no key and no per-call bill. The
> budget is ≤5s.
>
> **Update 2026-12-23: measured, not built.** A new process per command took
> 5.2–7.0s (over budget); one long-lived process took 2.5–4.9s. Small sample,
> model step only, all answers correct. So: build it long-lived, and use it as
> the fallback behind the phone's rules (decision 8). Details:
> `SESSION_NOTES.md` → "START HERE", stage 3.

On **2026-11-15** the user chose to stop fighting local-model latency and use a
hosted API: **Claude Haiku 5.5** (`claude-haiku-5-5`) through the official
`anthropic` SDK. This knowingly reverses the original "no cloud AI, no paid
API" rule — command text (including contact names and reminder titles) now
goes to Anthropic. The PC brain server stays; only the model call changed.

- `BRAIN_PROVIDER` picks the provider: `anthropic` (default) or `ollama`.
  `brain/model_client.py` is the seam; each provider is its own module.
- The key lives in `brain-server/.env` (`ANTHROPIC_API_KEY`), which is
  gitignored. Never commit it, print it, or paste it into a command.
- On this model: no `temperature` (it's rejected), thinking is on by default
  so the answer is read from the `text` block by type, and `effort` is `low`.
- **Server startup takes 15–28s** with this provider (measured 2026-11-16):
  importing the `anthropic` package is slow on this PC. It is paid once, in
  warm-up, before the server accepts requests — not per command. `--reload`
  pays it again on each code change.
- API latency and accuracy have **not been measured on this machine yet** as of
  2026-11-16. `scripts/dev/eval-model.py` measures both; record the numbers
  here once it has been run rather than assuming the win.

The local path (`BRAIN_PROVIDER=ollama`) is unchanged and its problem is
**unsolved, deliberately left alone**: 4–47s per command in the server logs,
plus wrong relative times ("in 20 minutes" at 18:10 came back as 19:30).
`qwen2.5:7b-instruct` → `qwen2.5:3b-instruct` was tried explicitly for speed and
**measured to make no meaningful difference** — this box has no GPU, so the cost
is CPU-bound token generation. Don't propose "just use a smaller model" as if
it's untested. Untried levers, if the local path is ever revisited: a much
smaller model (1.5b/0.5b, real accuracy risk), constraining `num_predict`, or a
GPU. Its cold start *is* solved (warm-up at startup + `keep_alive`).

### 5. `Call` opens the dialer; it does not place calls
`ACTION_DIAL`, not `ACTION_CALL` — the user confirms. Upgrading is a one-line
change, deliberately deferred until trusted. Treat as a safety default.

### 5b. `CloseApp` is recognised but deferred — it must not claim success
"close chrome" is still understood as `CloseApp` (the intent stays in the
schema and the sealed class), but execution returns a `Failure`: "Closing apps
isn't supported yet." Decided 2026-11-15, to ship the other four actions first.

History, so it isn't rediscovered:
- A normal app cannot force-stop another app. `killBackgroundProcesses` only
  touches background processes; `forceStopPackage` needs a signature-level
  permission a sideloaded app is not granted.
- An Accessibility Service that opened Recents and swiped the app's card away
  was built as a first pass and then **removed** in commit `39e0ad9` (the
  server log shows repeated "close chrome" attempts on 2026-09-14/15; what
  they showed on the phone was not recorded). It is recoverable from
  `39e0ad9^` (`accessibility/CloseAppAccessibilityService.kt`, its manifest
  entry and `res/xml/accessibility_service_config.xml`).
- `39e0ad9` replaced it with a reflection probe of `forceStopPackage` that
  reported "Closed X" no matter what happened. Its on-device result was never
  written down. That false success is why this is now an honest Failure.

If CloseApp is picked up again, the accessibility route is the realistic one;
it needs the service enabled by hand, and MIUI turns the global accessibility
toggle off (without self-healing) whenever the app is force-stopped.

### 6. Build from the CLI with JDK 17 — not the bundled JBR, not the GUI
Android Studio here bundles **JDK 25, which Gradle 8.9 rejects**. Use Eclipse
Temurin 17. The whole loop is command-line so it can be driven without the user
clicking through the IDE:

```bash
export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"
cd android-app && ./gradlew.bat assembleDebug
```

`adb` lives at `$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe` — **use that
one.** There's an ancient `C:\Windows\adb.exe` (v1.0.32) on PATH that predates
wireless pairing and will fail confusingly.

### 7. Tests split by "does this need real hardware"
Fast JVM/pytest tests for pure logic; **no Robolectric**. `ActionExecutor`,
`AppResolver`, `ContactResolver`, and the accessibility service are validated
on-device, not mocked — mocking them would test the mocks. The model's
*judgment* isn't unit-tested either; one opt-in `pytest -m live` smoke test
checks the pipe (server → Ollama → schema-valid JSON), nothing more.

### 8. Fixed rules on the phone first, the model as fallback
Agreed with the user and **built 2026-12-23, first tried on the phone
2026-12-25**. The
five actions are narrow enough that common phrasings can be recognised by plain
Kotlin rules: instant, free, and working with no server. Only what no rule
matches goes to the server.

Code: `rules/PhoneRules.parse(text, now) -> ActionIntent?`, called by
`intent/CommandInterpreter`. The plan with the full grammar is
`docs/superpowers/plans/2026-12-23-phone-rules.md`; the tables in the
`PhoneRules*Test` classes are the current truth.

- Why: the user needs the agent away from home and with the PC off, and even
  the best measured model path costs seconds per command.
- A rule matches the **whole** sentence or not at all. A partial match, or a
  sentence that can be read two ways, must go to the server, never be acted on.
  A needless miss is cheap; a reminder at the wrong time is not.
- `Title.isSafe` is what enforces that for reminders and events: a day, date or
  duration the time parser didn't consume stays in the title, and the title is
  then refused ("remind me to call mom **the day after** tomorrow at 8am"). Its
  word lists can't be complete, so the result line always shows the chosen day
  and time.
- Time defaults (the first two set by the user): "at 6" with no am/pm and no day
  is the next 6 o'clock to come; "tomorrow at 8" with no am/pm goes to the
  server. Likewise "at 9pm" once 9pm has passed is tomorrow; a weekday that is
  today's, and a clock time that a summer-time change skips or repeats, go to
  the server.
- **Events at night are asked about, not guessed** (user's decision,
  2026-12-25): an event with no am/pm whose next clock time falls between
  midnight and 6 AM gets the question "1 AM or 1 PM?" (`rules/AmOrPm`). The
  phone asks because the server can't: its reply is one of 6 fixed intents.
  Reminders keep the "next 6 o'clock" default and are never asked about.
- **Repeats** (user's decision, 2026-12-25): the sentence is tried as heard, and
  only if that fails, again with words said twice in a row taken out
  (`rules/Repeats`). A repeated number is left alone: "at 10 to 10 to call mom"
  is 9:50, not 10:00. "open chrome chrome" matches a rule, so its second reading
  is used only when no app or contact has the first name.
- In `rules/`, write regex classes out (`[0-9]`, `[a-z]`, `\p{L}`). Android's
  engine reads `\b`, `\w` and `\d` as Unicode and the desktop JVM doesn't, so
  a passing JVM test wouldn't prove anything about the phone.
- Rules produce the same sealed `ActionIntent`, so decision 1 is unchanged.
- The server may move off this PC (a VM or a friend's desktop). It has no
  authentication today; add it before it leaves the home LAN.
- Message content may be sent to Claude when a feature needs it.

### 9. A reminder is an alarm in the Clock app
User's decision, 2026-12-25: that is where they look for it and how they expect
it to behave. It replaces PhoneAgent's own notification where possible.

- Android's `ACTION_SET_ALARM` takes an hour and a minute, never a date. So only
  the next 24 hours go there (`reminder/ClockAlarm`); anything later would ring
  on the wrong day. A later reminder stays PhoneAgent's own: a notification with
  the alarm sound, which plays through once rather than until it is stopped.
- The request returns no result, so `ClockApp` checks that the phone's next alarm
  is the new one. If it isn't, PhoneAgent keeps the reminder itself, and if an
  earlier alarm hides the answer the result line says it wasn't checked. Don't
  report "set" unchecked: that was the CloseApp mistake (5b).
- Clock alarms have no seconds: "in 2 minutes" goes to the nearest minute.

### 10. Hebrew contacts are matched by sound
User's request, 2026-12-25. Recognition stays English only (decision 3), so it
writes "Abba" for אבא, and most of the user's contacts are in Hebrew.

- `resolver/HebrewSound` compares Latin letters with Hebrew ones by fixed costs;
  `ContactMatch` picks. No model, no network, no translation beyond a few family
  words ("mom" is אמא). Hebrew is hardcoded; the user agreed to that.
- Order: a whole name before a part of one, and in each English before Hebrew. So
  "Emma" is the contact אמא rather than "Emma Tours".
- When several fit, the user picks from a list (`ExecutionResult.Choose`); the
  app doesn't guess who to call. The dialer still opens without calling (5).
- The names in `HebrewSoundTest` are the current truth. Add the ones that fail on
  the phone there, and keep its list of names that must not match.

---

## MIUI/HyperOS gotchas (rediscovered the hard way)

- **`INSTALL_FAILED_USER_RESTRICTED`** — MIUI blocks ADB installs until "USB
  debugging (Security settings)" is on, which **requires a Mi account login**.
- **`pm grant` is blocked** (`SecurityException: GRANT_RUNTIME_PERMISSIONS`).
  Permissions must be tapped through on the device; can't be scripted.
- **Wireless ADB ports change** whenever the toggle is touched, and the pairing
  port differs from the connect port. Pairing codes expire in ~1 minute — have
  the command ready *before* asking the user to open the dialog.
- **`CloseApp` is deferred** — see decision 5b for why and what was tried.
- The phone's UI is in **Hebrew**; MIUI labels also drift between versions, so
  give the user positional hints, not just exact label text. `SpeechModule`
  pins the recognizer to `en-US` so recognition doesn't follow the device
  locale (English-only is decision 3). All transcripts in the 2026-12-25 logs
  came back in English.
- **Cleartext HTTP is blocked by default.** The manifest sets
  `usesCleartextTraffic="true"` on purpose — the LAN server has no TLS.

- **Reminders after a reboot need "Autostart"** turned on for the app: MIUI
  withholds the boot broadcast otherwise. Not yet confirmed on this phone.

## Environment notes

- **RAM is tight (16GB).** Background processes have been OOM-killed here.
  Resident Ollama models are the usual culprit — `ollama stop <model>` and
  `./gradlew.bat --stop` free several GB. With the default hosted provider
  nothing needs to be resident, so Ollama can stay stopped.
- Python deps: `.venv/Scripts/python.exe -m pip install -r requirements.txt`
  from `brain-server/`.
- `scripts/dev/`: `status.sh` (read-only state snapshot), `start-server.sh`,
  `build-install.sh`, `eval-model.py` (model accuracy + latency on fixed
  phrases; makes real, billed requests with the default provider).
- Logs: the server writes a rotating **UTF-8** file (explicitly, or Windows
  mangles Hebrew into mojibake — there's a regression test). The app logs under
  logcat tag **`PhoneAgent`** and to a file the user shares with its Report
  button. Log through `diagnostics/AppLog`, not `Log`, or it isn't in the report.
- Start the server: `.venv/Scripts/python.exe -m uvicorn brain.main:app --host 0.0.0.0 --port 8787 --reload`

## Working agreements with this user

- **No debugging connection to the phone** (2026-12-25): connecting each time is
  a nuisance for them. Hand over an APK (`scripts/dev/build-apk.sh`) and debug
  from the log they send. Batch changes, since every build is a manual install.
- **Versions** (2026-12-25): `x.y.z`, shown on the main screen so the user can
  tell which build is installed. It is `appVersion` in `app/build.gradle.kts`.
  Every build they get has a new one: `z` for a fix or small change, `y` for a
  significant change (a feature), `x` for a fundamental one. `build-apk.sh`
  refuses to build a second commit under the same version, and marks each build
  with a local `vX.Y.Z` tag.

- **No paid, metered API usage.** The user refuses per-call LLM API costs.
  State any cost up front and lead with free options. Their existing Claude
  subscription is fine.
- Installing Python packages is allowed (2026-11-17). If the permission check
  still blocks it, tell the user the exact command to run themselves.
- **Standalone repo since 2026-12-13**, at `C:\Users\Lenovo\Desktop\tech\phone-agent`.
  It was split out of the `talthegever/self-using-utils` monorepo (where it
  lived under `ai/phone agent/`) with `git subtree split`, so history is kept
  but **every commit hash changed**: hashes quoted in these docs are the new
  ones. On 2026-12-14 the old copy (the whole `ai/` folder) was removed from
  the monorepo; it survives only in that repo's history.
- **Remote: `talthegever/phone-agent` on GitHub, public since 2026-12-25**
  (created 2026-12-14); `main` is the version the user goes with. Everything
  committed is public, so **nothing from the phone's logs goes into the repo as
  it is**: contact names, numbers, titles. Use made-up ones in tests and notes. `gh` is signed in and set up for git, so `git push` works from
  Claude's shell (`gh` is at `C:\Program Files\GitHub CLI\gh.exe` if it isn't
  on PATH). Routine local commits are pre-authorized; push when the user
  asks. Standing limit: **don't delete anything already on a remote**.
- Never commit `brain-server/.env`.
- `.gitattributes` pins `*.sh`, `gradlew` and `pre-push` to LF: this
  machine has `core.autocrlf=true`, and a CRLF shell script fails in bash.
- A `scripts/hooks/pre-push` gate exists (runs both suites). **Not
  activated**: `git config core.hooksPath scripts/hooks` turns it on; the
  user's call.
- The user prefers being told the honest measured result over an optimistic
  one — several decisions above exist *because* a hoped-for win was measured
  and didn't materialize. Say so plainly when that happens.
