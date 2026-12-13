# PhoneAgent — session notes

**Read `CLAUDE.md` first** — it has the load-bearing decisions and why. This
file is the log of what is actually built and verified versus not. It goes
stale; check before trusting it.

## START HERE — next steps as of 2026-12-13

This section is the handoff. Everything below it is the older log.

### Where things stand
- **2026-12-13: split out of the monorepo** into its own repo at
  `C:\Users\Lenovo\Desktop\tech\phone-agent`, history kept (step 1 below is
  done). Commit hashes changed; the ones quoted in these docs were remapped.
  No remote yet. The commits from `1b1a794` on were never pushed anywhere:
  the old `talthegever/self-using-utils` remote doesn't have them either.
- Nothing from the 2026-11-15/16 work has been installed on the phone.
- The server defaults to `BRAIN_PROVIDER=anthropic` with no key, so it answers
  every command 503. **Out of the box nothing is understood.** The paid API
  was declined (decision 4). Workaround today: `BRAIN_PROVIDER=ollama` in
  `brain-server/.env` (slow: 4–47s).
- **Chosen direction (2026-11-17): use the Claude Code CLI (`claude -p`) as
  the model provider.** It runs on the user's existing Claude subscription, so
  there's no API key and no per-call bill. Not built, not measured.

### Steps, in order
1. **DONE 2026-12-13.** Kept for reference. What remains: decide whether
   this repo gets a GitHub remote, and whether to remove `ai/phone agent/`
   from the monorepo (a deletion there, so ask first).
   **Split the project out of the monorepo.** Copying the folder loses the
   git history, and the docs point at it (`39e0ad9^` for the CloseApp
   accessibility service, the Whisper revert around 2026-09-11). To keep the
   history, from the monorepo root:
   ```bash
   git subtree split --prefix="ai/phone agent" -b phoneagent-only
   # then, in an empty folder:
   git init && git pull <path-to-self-using-utils> phoneagent-only
   ```
   Commit hashes change in the new repo, so update the hashes quoted in
   `CLAUDE.md` / this file (`git log --oneline` + match by message). If the
   history isn't wanted, a plain folder copy plus `git init` is fine.
   After splitting:
   - The monorepo's root `.gitignore` (`*.txt`, `.idea/`) no longer applies.
     `brain-server/` and `android-app/` have their own `.gitignore` files.
     Add a root one with `.idea/`. `design.txt` and `requirements.txt` then
     need no `git add -f`.
   - Gitignored files aren't in the subtree: `brain-server/.env` (blank),
     `brain-server/.venv` (rebuild: `python -m venv .venv` +
     `pip install -r requirements.txt`), `android-app/local.properties`
     (Android Studio recreates it, or `sdk.dir=C\:\\Users\\Lenovo\\AppData\\Local\\Android\\Sdk`).
   - Rewrite the "Working agreements" in `CLAUDE.md`: the monorepo-only rules
     (scope to this folder, `ai/answerer/...` secrets, the nested repo,
     repo-wide `core.hooksPath`) stop applying. In the new repo the pre-push
     hook can be enabled with `git config core.hooksPath scripts/hooks`.
   - Claude's auto-memory is keyed to the folder path and won't follow. The
     one memory that matters is now in `CLAUDE.md` (working agreements: no
     paid API usage).
   - Decide where the new repo lives (new GitHub repo or local only).
     `talthegever/self-using-utils` stays as is: never delete anything on
     that remote.
2. **Fix push auth** (GitHub, not GitLab, so `gh`, not `glab`). Either:
   - `git push` from a normal terminal and sign in when the browser window
     opens. If it fails with no window, delete `git:https://github.com`
     under Windows Credential Manager → Windows Credentials and retry. Or:
   - `winget install --id GitHub.cli`, reopen the terminal,
     `gh auth login` (GitHub.com → HTTPS → authenticate Git → browser),
     `gh auth setup-git`. After that Claude can push on its own too.
3. **Build the `claude -p` provider** as `brain/claude_cli_client.py` behind
   `brain/model_client.py` (add a branch in `_provider()`, e.g.
   `BRAIN_PROVIDER=claude_cli`, and make it the default once measured). It runs
   `claude -p` as a subprocess. Flags to try, all confirmed to exist in
   `claude --help` on v2.1.326:
   - `--model haiku` (or `claude-haiku-5-5`), `--effort low`
   - `--system-prompt "<prompt.SYSTEM_PROMPT>"` to replace Claude Code's big
     default prompt. This is the main latency lever.
   - `--json-schema '<INTENT_SCHEMA>'` and `--output-format json`. The answer is
     inside the JSON envelope. `schema.py` still validates it (decision 1:
     the schema narrows, it is not a gate).
   - `--tools ""` (or `--disallowedTools` for everything) so it can't run
     anything, plus `--no-session-persistence`, `--strict-mcp-config`,
     `--setting-sources ""`, so it doesn't load MCP servers, settings or
     CLAUDE.md from the server's folder.
   - **Do not use `--bare`:** it only accepts `ANTHROPIC_API_KEY`, never the
     subscription login.
   Things to measure or verify. Record them here and in decision 4:
   - Latency per call. The budget is **≤5s end to end**. Each call starts a
     new Node process, and the phone's read timeout is 60s.
   - Accuracy, with `scripts/dev/eval-model.py`.
   - That the subscription login works from the server process (the CLI must
     be signed in as the same Windows user).
   - That usage limits are shared with interactive Claude Code use.
   - That the subscription terms allow this personal use.
   - That "close chrome" stays `CloseApp`.
   If one subprocess per call is too slow, the next lever is one long-lived
   `claude -p --input-format stream-json --output-format stream-json`
   process fed one command at a time (unmeasured).
4. **Move time arithmetic out of the model** (any provider): models are bad
   at "in 20 minutes" at 18:10 (decision 4). Today `prompt.py` asks the model
   to resolve relative times into absolute ones. Better: the model emits an
   offset or the time phrase, and `schema.py`/Python computes the absolute
   time from the phone's `now`. Do this test-first; it's pure logic.
5. **Phone check-through.** The old step 3 below still applies unchanged. It
   works with any provider that answers.
6. Optional fallbacks if `claude -p` fails the 5s budget: a free hosted API
   tier (Groq, Gemini, OpenRouter free, GitHub Models; terms, limits and
   data use unverified), a 0.5b/1.5b local model with capped output, or
   plain regex rules for the 6 intents with the model only as fallback.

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
2. **Push.** Commits from `1b1a794` on are local only: on 2026-11-16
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
- GitHub push auth goes through Git Credential Manager. As of 2026-11-16 the
  stored token is rejected; see "NOT verified yet", step 2.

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
