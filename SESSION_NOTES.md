# PhoneAgent — session notes

**Read `CLAUDE.md` first** — it has the load-bearing decisions and why. This
file is the log of what is actually built and verified versus not. It goes
stale; check before trusting it.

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

**android-app** (commit `19debb2`)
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
2. **Push.** Commits from `19debb2` on are local only: on 2026-11-16
   `git push` failed with "Invalid username or token" — the token stored in
   Git Credential Manager is no longer accepted and needs a fresh sign-in.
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
  needs the repo-wide `git config core.hooksPath "ai/phone agent/scripts/hooks"`.
- v2 backlog unchanged (`design.txt` section 13): screen/notification reading
  (the original motivation), wake word, TTS, direct dial.

## Environment
- Start the server: `scripts/dev/start-server.sh`, or from `brain-server/`
  `.venv/Scripts/python.exe -m uvicorn brain.main:app --host 0.0.0.0 --port 8787`.
- `scripts/dev/status.sh` is a read-only snapshot of adb, server, credentials
  and permissions.
- RAM is tight (16GB). With the hosted provider Ollama can stay stopped;
  `./gradlew.bat --stop` frees the Gradle daemon.
- GitHub push auth goes through Git Credential Manager. As of 2026-11-16 the
  stored token is rejected; see "NOT verified yet", step 2.

## History (2026-09-08 to 2026-09-17)
- `9c651b4` v1 app + server; `d7a5275` tests + pre-push hook.
- Server-side Whisper STT plus a language setting and a "switch language?"
  dialog were built, verified, and **reverted** on 2026-09-11: ~24s per
  command. Recoverable from git history around that date.
- `a86eca1` swapped `qwen2.5:7b-instruct` for `3b` hoping for speed;
  measured, no meaningful difference (no GPU).
- 2026-09-14: commands for Call, Calendar and Reminder reached the server
  from the phone; what happened on the phone was not recorded.
- `95353d3` (2026-09-17, a work-in-progress snapshot): removed the CloseApp
  accessibility service, added a `forceStopPackage` probe that always
  reported success, narrowed the re-listen rule to "not understood" only,
  and added `scripts/dev/`. The probe's on-device result was not recorded.
