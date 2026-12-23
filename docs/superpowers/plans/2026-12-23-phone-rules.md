# Phone Rules (Stage 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Common commands are understood by plain Kotlin rules on the phone, with no server; everything else still goes to the server. Two execution bugs and the server tests' log leak are fixed on the way.

**Architecture:** A pure parser `PhoneRules.parse(text, now) -> ActionIntent?` returns the existing sealed `ActionIntent`, or `null` for "no rule matched the whole sentence, ask the server". `CommandInterpreter` (pure, JVM-testable) tries the rules, then an optional server function. `MainActivity` only wires it to the UI and the executor.

**Tech Stack:** Kotlin, java.time, JUnit 4 (plain JVM); Python, pytest.

**Spec:** `SESSION_NOTES.md` "START HERE", stage 1, and `CLAUDE.md` decisions 1, 2, 5b, 7, 8.

## Global Constraints

- **Match the whole sentence or return `null`.** Never act on part of a command. When a sentence can be read two ways, return `null`. A needless `null` is cheap; a wrong action is not.
- Rules never return `ActionIntent.Unknown` and never throw. They only return `null` or one of the five real actions.
- Slot values are raw text. No package name, resolved contact or number lookup in the rules.
- The parser package `com.phoneagent.app.rules` has no `android.*` import.
- Work on whitespace-separated tokens. In regexes use explicit classes (`[0-9]`, `[a-z]`, `\p{L}`), never `\b`, `\w` or `\d`: Android's regex engine treats those as Unicode-aware and the desktop JVM does not, so tests would not prove phone behaviour.
- No new dependencies. No Robolectric, no mocked Android classes (decision 7).
- `now` is a `ZonedDateTime`; tests always pass it explicitly. Test clock: `2026-11-15T18:10:00+02:00[Asia/Jerusalem]`, a **Sunday**.
- Times are truncated to whole seconds.
- "at 6" with no am/pm and no day is the next 6 o'clock to come (12-hour sense: 06:00 or 18:00). A day plus a clock with no am/pm ("tomorrow at 8") is `null`.
- "close X" still parses to `CloseApp`; execution still answers "Closing apps isn't supported yet."
- Tests first. Commit locally at the end of each task on `feature/phone-rules`. Never push, never touch `main`.
- Commit messages end with `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`.
- Android tests: `export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"; cd android-app && ./gradlew.bat testDebugUnitTest --console=plain` (add `--tests "<class>"` while iterating). Server tests: `cd brain-server && ./.venv/Scripts/python.exe -m pytest -q`.
- Paths below: `MAIN` = `android-app/app/src/main/java/com/phoneagent/app`, `TEST` = `android-app/app/src/test/java/com/phoneagent/app`.

## Review Focus

1. Speech recognition writes "6:00 PM" with a no-break or narrow no-break space (U+00A0, U+202F), or "6 p.m." at the end of a sentence: must parse like "6pm". (Tasks 3, 4)
2. A day word the time parser did not consume ("the day after tomorrow at 8am", "every friday at 8am", "on december 25 at 9am"): must be `null`, never an action today or tomorrow with the day left in the title. (Task 5)
3. A clock that does not exist because of the summer-time change: `null`, not a silently shifted time. "in 2 hours" across the change stays two real hours. (Task 3)
4. A sentence that talks about an event instead of creating one ("cancel my meeting tomorrow at 3pm", "meeting with yossi moved to tomorrow at 3pm"): `null`. (Task 5)
5. A reminder set after the app process was restarted while an older reminder is still pending: must get a different id. (Task 2)

---

### Task 1: Server tests stop writing to the real log

`brain/main.py` calls `configure_logging()` at import, so importing it from a test opens `brain-server/logs/server.log`.

**Files:**
- Create: `brain-server/tests/conftest.py`
- Test: `brain-server/tests/test_log_isolation.py`

- [ ] **Step 1: Write the failing test**

```python
REAL_LOG = Path(logging_config.__file__).resolve().parent.parent / "logs" / "server.log"

def test_commands_sent_by_tests_do_not_reach_the_real_log():
    marker = f"log-isolation-{uuid.uuid4()}"
    with patch("brain.main.call_model", return_value='{"intent": "Unknown", "slots": {}}'):
        TestClient(app).post("/parse-intent", json={"text": marker})
    assert not REAL_LOG.exists() or marker not in REAL_LOG.read_text(encoding="utf-8")

def test_the_log_path_is_redirected_for_the_whole_test_run():
    assert logging_config.LOG_FILE != REAL_LOG
    assert logging_config.LOG_DIR != REAL_LOG.parent
```

- [ ] **Step 2: Run it.** Expected: both FAIL. (This writes one last marker line to the real log; leave the user's log file alone, do not clean it.)
- [ ] **Step 3: Write `conftest.py`.** At module level (it is imported before any test module) point `logging_config.LOG_DIR` and `LOG_FILE` at a fresh temporary directory. In `pytest_unconfigure`, close and detach the `brain` logger's handlers, then remove the directory: Windows cannot delete an open file. No production code changes.
- [ ] **Step 4: Run the full server suite.** Expected: 59 passed, 1 deselected, and `brain-server/logs/server.log` unchanged (compare size before and after).
- [ ] **Step 5: Commit** `Server tests: keep test traffic out of the real log`

---

### Task 2: Execution fixes: unique reminder ids, event end, readable times

**Files:**
- Create: `MAIN/reminder/ReminderIds.kt`, `MAIN/action/EventEnd.kt`, `MAIN/action/TimeText.kt`
- Modify: `MAIN/reminder/ReminderScheduler.kt`, `MAIN/action/ActionExecutor.kt`
- Test: `TEST/reminder/ReminderIdsTest.kt`, `TEST/action/EventEndTest.kt`, `TEST/action/TimeTextTest.kt`

**Interfaces (produces):**
- `class ReminderIds(private val load: () -> Int, private val save: (Int) -> Unit) { fun next(): Int }`
- `object EventEnd { fun isInvalid(start: OffsetDateTime, end: OffsetDateTime?): Boolean }`
- `object TimeText { fun format(time: OffsetDateTime, zone: ZoneId = ZoneId.systemDefault()): String }`

- [ ] **Step 1: Write failing tests**

`ReminderIdsTest` (back `load`/`save` with a local `var`):
- two calls to `next()` return different ids
- a second `ReminderIds` over the same stored value does not repeat the first one's id (process restart)
- with the stored value at `Int.MAX_VALUE`, `next()` returns `1` and does not overflow

`EventEndTest`, start `2026-11-16T14:00:00+02:00`: end one hour later is valid; `null` end is valid; end equal to start is invalid; end before start is invalid; `2026-11-16T12:30:00Z` is valid (compared as instants).

`TimeTextTest`, zone `Asia/Jerusalem`: `2026-11-15T18:30:00+02:00` gives `Sun 15 Nov, 18:30`; `2026-11-15T16:30:00Z` gives the same text.

- [ ] **Step 2: Run them.** Expected: compilation fails, the types do not exist.
- [ ] **Step 3: Implement the three units.** `next()` is `@Synchronized`, computes the following id, saves it, returns it. `TimeText` uses pattern `EEE d MMM, HH:mm` with `Locale.ENGLISH`.
- [ ] **Step 4: Use them.**
  - `ReminderScheduler`: replace `title.hashCode()` with `ReminderIds.next()`, backed by `SharedPreferences` file `phoneagent_reminders`, key `last_reminder_id`, default `0`, saved with `commit()` (alarms outlive the process, so the counter must too). Comment why it is not derived from the title.
  - `ActionExecutor.createCalendarEvent`: after the past-time check and before the calendar lookup, an invalid end returns `Failure("That event would end (<end>) before it starts (<start>).")`, or for equal instants `Failure("That event would end at the same time it starts (<start>).")`.
  - Every time shown to the user goes through `TimeText.format`. Success messages: `Reminder set: "<title>" for <time>.` and `Added "<title>" to your calendar for <start>.` (with an explicit end: `for <start> until <end>.`). Drop the raw event URI from the message.
  - `ActionExecutor.execute`: add a last `catch (e: Exception)` returning `Failure("That didn't work on the phone (${e.message}).")`. Until now such an error was misreported by `MainActivity` as a server connection problem; Task 6 moves execution out of that try block.
- [ ] **Step 5: Run the full Android suite.** Expected: all pass (40 existing plus the new ones).
- [ ] **Step 6: Commit** `Fix reminders with the same title replacing each other, and events that end before they start`

---

### Task 3: Time phrases

**Files:**
- Create: `MAIN/rules/TimePhrase.kt`
- Test: `TEST/rules/TimePhraseTest.kt`

**Interfaces (produces):**
```kotlin
internal data class TimeSpan(val start: OffsetDateTime, val end: OffsetDateTime?)
internal object TimePhrase {
    /** The number words the rules know, "one".."twelve", fifteen, twenty, thirty, forty, fifty. */
    val NUMBER_WORDS: Map<String, Int>
    /** One point in time, or null unless every word is part of it. [words] are lowercase tokens. */
    fun moment(words: List<String>, now: ZonedDateTime): OffsetDateTime?
    /** A moment (end = null) or a from-to range. */
    fun span(words: List<String>, now: ZonedDateTime): TimeSpan?
}
```

**Grammar.** Every token must be consumed.
- *amount*: digits (1 to 3 of them, value ≥ 1) or a number word
- *relative*: `in` + one of: amount `minute(s)|min(s)`; amount `hour(s)|hr(s)`; `a minute`; `an hour`; `half an hour`; `an hour and a half`; amount hours, optional `and`, amount minutes
- *explicit clock*: `H[:MM]` + am/pm, attached or as a second token, written `am`, `pm`, `a.m.`, `p.m.`, `a.m`, `p.m` (hour 1-12); or 24-hour `H:MM` with hour 0 or 13-23; or `noon`
- *bare clock*: `H` or `H:MM` with hour 1-12 and no leading zero, or a number word one..twelve; optional `o'clock`
- *day*: `today`, `tomorrow`, a full English weekday name, or `on` + weekday
- *moment*: relative | `at` clock | `at midnight` | day [`at`] explicit-clock | `at` explicit-clock day
- *range*: [day] `from` explicit-clock `to|until|till` explicit-clock [day] (at most one day)

**Meaning.**
- Clock with no day: the next occurrence strictly after `now`. A bare clock picks the earliest of its am and pm readings.
- `today`/`tomorrow`: that date, even if already past ("today at 8am" at 18:10 stays today; the executor reports it).
- Weekday: the next such date. If it is today's weekday, `null`: today or next week is a guess.
- `null`: day + bare clock, day + midnight, a clock in a summer-time gap, a range whose end is not after its start on the start's date.
- Relative times are real elapsed time.

- [ ] **Step 1: Write the failing test.** A table test: helper `at(phrase)` lowercases, splits on spaces and calls `moment` with the test clock. Expected values are `+02:00`:

| Phrase | Expected |
|---|---|
| in 20 minutes / in twenty minutes / in 20 min | 11-15T18:30 |
| in a minute | 11-15T18:11 |
| in an hour / in 1 hour / in one hour | 11-15T19:10 |
| in half an hour | 11-15T18:40 |
| in an hour and a half / in 1 hour and 30 minutes / in 1 hour 30 minutes | 11-15T19:40 |
| at 9pm / at 9 pm / at 9 p.m. / at 9:00 PM / at 21:00 | 11-15T21:00 |
| at 6pm (just passed) | 11-16T18:00 |
| at 6 / at six / at 6 o'clock / at 6:00 | 11-16T06:00 |
| at 7 | 11-15T19:00 |
| at 6:30 | 11-15T18:30 |
| at 12 / at midnight / at 12am | 11-16T00:00 |
| at noon / at 12pm | 11-16T12:00 |
| today at 8am | 11-15T08:00 |
| tomorrow at 8am / tomorrow 8am / at 8am tomorrow | 11-16T08:00 |
| on wednesday at noon / wednesday at 12pm / at noon on wednesday | 11-18T12:00 |

`null` from `moment`: empty list, `tomorrow`, `at`, `in 0 minutes`, `in 20`, `in 2 days`, `at 13pm`, `at 0am`, `at 25:00`, `at 6:75pm`, `at 6:5pm`, `at 18`, `at 08:00`, `at 1 2pm`, `tomorrow at 8`, `today at 6`, `on wednesday at 6`, `tomorrow at midnight`, `sunday at 9pm`, `next friday at 8am`, `at 9pm at 10pm`, `tomorrow at 8am tomorrow`, `at 9pm please`, `tomorrow in 20 minutes`.

`span`: `tomorrow from 2pm to 3:30pm` and `from 2pm to 3:30pm tomorrow` give 11-16T14:00 to 15:30; `from 7pm until 8pm` gives 11-15T19:00 to 20:00; `from 2pm to 3pm` gives 11-16; `tomorrow at 3pm` gives a `null` end. `null`: `tomorrow from 2 to 3pm`, `from 3pm to 2pm`, `from 2pm to 2pm`, `from 11pm to 1am`, `from 2pm`, `tomorrow from 2pm to 3pm tomorrow`.

Separate tests:
- `now` = 2026-03-27T01:00+02:00[Asia/Jerusalem], the night clocks jump from 02:00 to 03:00: `at 2:30am` is `null`; `in 2 hours` is `2026-03-27T04:00+03:00`. If this JDK's zone data puts the change elsewhere, find the gap with `zone.rules.nextTransition` and say so in the report.
- `now` with nanoseconds: `in 20 minutes` has none in the result.

- [ ] **Step 2: Run it.** Expected: compilation fails.
- [ ] **Step 3: Implement `TimePhrase.kt`.** Parse a clock from one token, or from two when the second is exactly a meridiem or `o'clock`. Never join arbitrary tokens ("1 2pm" is not "12pm").
- [ ] **Step 4: Run it, then the full suite.** Expected: pass.
- [ ] **Step 5: Commit** `Phone rules: parse time phrases`

---

### Task 4: Rules for opening, closing and calling

**Files:**
- Create: `MAIN/rules/PhoneRules.kt`, `MAIN/rules/Sentence.kt`
- Test: `TEST/rules/PhoneRulesAppAndCallTest.kt`, `TEST/rules/SentenceTest.kt`

**Interfaces:**
- Consumes: `TimePhrase.NUMBER_WORDS`.
- Produces:
```kotlin
object PhoneRules { fun parse(text: String, now: ZonedDateTime): ActionIntent? }

/** A command split into words: [words] keep the user's spelling, [lower] is the same list in lowercase. */
internal class Sentence private constructor(val words: List<String>, val lower: List<String>) {
    companion object { fun of(text: String): Sentence? }
}
```

**`Sentence.of`:** treat every Unicode space (including U+00A0 and U+202F) as a separator; turn `’` into `'`; drop trailing `.`, `!`, `?`, `,` from the sentence (keeping the final dot of `a.m.`/`p.m.` is not needed, `p.m` parses too); drop one leading `please` and one trailing `please`. Return `null` for an empty result, for more than 200 characters, and for **joined commands**: a joiner (`and`, `then`, `also`, `plus`, `&`, or a word ending in `,` or `;`), any further joiners or `please`, then one of `open launch close call dial remind set add create schedule`.

**Rules:**
- `open|launch NAME` gives `OpenApp(NAME)`; `close NAME` gives `CloseApp(NAME)`. Drop a leading `the` and a trailing `app` or `application`, as long as a name remains.
- `call|dial NUMBER` gives `Call(null, digits)`: the rest consists only of `[0-9 ()-]` with an optional leading `+`, and has 3 to 15 digits. The slot keeps `+` and the digits only.
- `call|dial NAME` gives `Call(NAME, null)`.
- NAME keeps the user's spelling and is 1 to 4 words of letters and marks (any language), `'`, `-` and `.`; app names may also contain digits, `+` and `&`. It is `null` if any lowercase word is in the blocked set, because then it is a longer request and not a name:
  - both: `a an and or but then to for from in on at with by if when while after before until till unless instead not no don't never wait it this that these those me my him her them us up off out back again now later soon please today tomorrow tonight yesterday morning afternoon evening noon midnight every next`
  - contacts also: `the of`, and every key of `NUMBER_WORDS`, plus `zero`
- `start`, `quit` and every other verb: no rule.

- [ ] **Step 1: Write failing tests.** `parse` with the test clock.

| Command | Expected |
|---|---|
| open spotify / Open Spotify. / please open spotify / open spotify please | `OpenApp` "spotify" or "Spotify", as spelled |
| launch the camera / open the camera app | `OpenApp("camera")` |
| open google maps | `OpenApp("google maps")` |
| open 9gag | `OpenApp("9gag")` |
| close chrome | `CloseApp("chrome")` |
| call mom / dial mom | `Call("mom", null)` |
| call ביבי | `Call("ביבי", null)` |
| call Dr. Cohen | `Call("Dr. Cohen", null)` |
| dial 054-555-1234 / call 054 555 1234 | `Call(null, "0545551234")` |
| call +972 54-555-1234 | `Call(null, "+972545551234")` |

`null`: empty and blank text, `open`, `open the`, `open the app`, `call`, `call 5`, `call mom and open spotify`, `call mom, open spotify`, `open spotify then call mom`, `call mom and dad`, `call me an uber`, `call me`, `call a taxi`, `call the bank`, `call mom at 5pm`, `call mom tomorrow`, `call mom on speaker`, `call back`, `call it off`, `call nine one one`, `call 054-555-1234 tomorrow`, `call +`, `don't call mom`, `video call mom`, `open spotify and play music`, `open spotify or youtube`, `open spotify in 20 minutes`, `open settings no wait chrome`, `open a new tab`, `open up`, `start spotify`, `start a timer`, `what's the weather like`, `asdkjf random gibberish blah`, and a 5000-character string.

`SentenceTest`: `6:00\u202FPM` and `6:00\u00A0PM` split into two words; spelling is kept in `words`; `buy milk, eggs` is not a joined command; `buy milk and call mom` is.

- [ ] **Step 2: Run them.** Expected: compilation fails.
- [ ] **Step 3: Implement.** `PhoneRules.parse` builds a `Sentence` and returns the first non-null result of small private functions, one per rule.
- [ ] **Step 4: Run the full suite.** Expected: pass.
- [ ] **Step 5: Commit** `Phone rules: open, close and call`

---

### Task 5: Rules for reminders and calendar events

**Files:**
- Create: `MAIN/rules/ReminderRule.kt`, `MAIN/rules/EventRule.kt`, `MAIN/rules/Title.kt`
- Modify: `MAIN/rules/PhoneRules.kt` (try both rules after the Task 4 ones)
- Test: `TEST/rules/PhoneRulesReminderTest.kt`, `TEST/rules/PhoneRulesEventTest.kt`

**Interfaces:**
- Consumes: `Sentence`, `TimePhrase.moment`, `TimePhrase.span`, `TimePhrase.NUMBER_WORDS`.
- Produces: `internal object ReminderRule { fun match(s: Sentence, now: ZonedDateTime): ActionIntent.CreateReminder? }`, `internal object EventRule { fun match(s: Sentence, now: ZonedDateTime): ActionIntent.CreateCalendarEvent? }`, `internal object Title { fun isSafe(lower: List<String>): Boolean }`.

**Splitting a title from a trailing time:** try split points from the left and take the first where the remaining words are a complete time phrase (so the longest phrase wins). The title is everything before it, in the user's spelling, joined by single spaces.

**`Title.isSafe`** is what keeps a half-understood time from becoming an action. It returns `false` when the title:
- is empty
- contains a word in: `today tomorrow tonight yesterday tmrw tmr tomorow tommorow tommorrow morning afternoon evening night noon midnight now later am pm a.m. p.m. a.m p.m o'clock minute minutes min mins hour hours hr hrs second seconds day days week weeks weekend month months year years every each daily weekly monthly next last this`, a weekday or month name, or its usual abbreviation (`mon tue tues wed thu thur thurs fri sat sun jan feb mar apr jun jul aug sep sept oct nov dec`). Compare without trailing punctuation.
- contains a token shaped like a clock or date: `H:MM`, `H` with am/pm attached, `N/N`, `N.N`, or an ordinal such as `5th`
- contains `at in by from until till before after around past on` directly followed by a word that starts with a digit or is a number word
- contains `on the` followed by a word ending in `st`, `nd`, `rd` or `th`
- ends with `on` plus one or two words ("on christmas", "on my birthday"): probably a date
- ends with a dangling word: `on by until till before after from since or and to at in for around about except not the a an past half quarter`

**Reminder forms** (WHEN is a `moment`):
- `remind me to TITLE WHEN`
- `remind me WHEN to TITLE`
- `(set|create|add) [a] reminder to TITLE WHEN`
- `(set|create|add) [a] reminder [for] WHEN to TITLE`, where `for` may also replace `at` ("for 6pm", "for tomorrow at 8am")

In the WHEN-first forms WHEN is everything before the first `to`.

**Event forms** (WHEN is a `span`):
- `(add|create|schedule|set up) [a|an|the|my] TITLE WHEN`, also with one calendar phrase `(to|on|in) (my|the) calendar` directly before WHEN, at the very end, or directly after the verb. Remove the calendar phrase before splitting.
- `TITLE WHEN` with no verb, only when TITLE is `NOUN` or `NOUN with ...` and NOUN is not `call`
- NOUN: `appointment meeting lunch dinner breakfast brunch call interview lesson class party date session visit`

Without a calendar phrase, a verb form needs a title headed by a NOUN: the words before the first `with|at|for|about` are at most 4 and end in a NOUN, and the title does not contain `to`. With a calendar phrase any safe title is fine. In every form the title is refused if its first word is `event reminder alarm timer note task it this that something` or if it contains `cancel canceled cancelled cancelling move moved postpone postponed reschedule rescheduled delete remove change changed is isn't was wasn't`.

- [ ] **Step 1: Write failing tests** (dates are 2026, `+02:00`)

Reminders:

| Command | Title | Time |
|---|---|---|
| remind me to take out the trash in 20 minutes | take out the trash | 11-15T18:30 |
| set a reminder to call the bank at 9pm | call the bank | 11-15T21:00 |
| remind me tomorrow at 8am to take my pills | take my pills | 11-16T08:00 |
| Remind me to call Dana tomorrow at 8 a.m. | call Dana | 11-16T08:00 |
| remind me at 6 to buy milk and eggs | buy milk and eggs | 11-16T06:00 |
| remind me in an hour to go to the gym | go to the gym | 11-15T19:10 |
| set a reminder for 9pm to lock the door | lock the door | 11-15T21:00 |
| create a reminder for tomorrow at 8am to call Dana | call Dana | 11-16T08:00 |
| remind me to take 2 pills at 9:00\u202FPM | take 2 pills | 11-15T21:00 |

Reminder `null`s: `remind me to call mom`, `remind me at 9pm`, `remind me to at 9pm`, `remind me tomorrow at 8 to call mom`, `remind me to call mom tomorrow at 8`, `remind me to call mom tomorrow`, `remind me to buy milk on friday at 6`, `remind me to buy milk tmrw at 6`, `remind me the day after tomorrow at 8am to call mom`, `remind me to call mom the day after tomorrow at 8am`, `remind me to take out the trash every friday at 8am`, `remind me every day at 8am to take my pills`, `remind me to pay rent next friday at 8am`, `remind me to pay rent on the 5th at 9am`, `remind me to pay rent on the fifth at 9am`, `remind me to call mom on december 25 at 9am`, `remind me to call mom on christmas at 9am`, `remind me to call mom before tomorrow at 8am`, `remind me in 20 minutes to call mom at 9pm`, `remind me to look at 5 at 6pm`, `remind me to call mom at 9pm and open spotify`, `remind me to buy milk and open spotify at 9pm`, `remind me at 5 no 6 to call mom`, `remind me about the meeting at 3pm`, `don't remind me to call mom at 9pm`, `set a timer for 20 minutes`.

Events:

| Command | Title | Start | End |
|---|---|---|---|
| add a dentist appointment tomorrow at 3pm | dentist appointment | 11-16T15:00 | null |
| schedule lunch with dana on wednesday at noon | lunch with dana | 11-18T12:00 | null |
| meeting with yossi tomorrow from 2pm to 3:30pm | meeting with yossi | 11-16T14:00 | 11-16T15:30 |
| set up a meeting with Dana tomorrow at 3 p.m. | meeting with Dana | 11-16T15:00 | null |
| add yoga to my calendar tomorrow at 7am | yoga | 11-16T07:00 | null |
| add yoga tomorrow at 7am to my calendar | yoga | 11-16T07:00 | null |
| add to my calendar yoga tomorrow at 7am | yoga | 11-16T07:00 | null |
| add dinner with dana at 7 | dinner with dana | 11-15T19:00 | null |

Event `null`s: `please add to my calendar tomorrow morning`, `add to my calendar tomorrow at 3pm`, `add an event to my calendar tomorrow at 3pm`, `create an event tomorrow at 3pm`, `add a dentist appointment tomorrow`, `add a dentist appointment tomorrow at 3`, `schedule a 30 minute meeting tomorrow at 3pm`, `schedule lunch tomorrow at noon for an hour`, `cancel my meeting tomorrow at 3pm`, `meeting with yossi moved to tomorrow at 3pm`, `meeting with yossi cancelled tomorrow at 3pm`, `call with dana tomorrow at 3pm`, `add milk at 3pm`, `add milk to the shopping list at 3pm`, `add dinner to the shopping list at 5pm`, `schedule a text message to dana about lunch at 5pm`, `add a reminder to my calendar tomorrow at 8am`, `schedule a meeting every friday at 9am`, `schedule a meeting with dana tomorrow from 3pm to 2pm`, `schedule a meeting tomorrow at 3pm and call mom`.

- [ ] **Step 2: Run them.** Expected: the positive cases FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run the full suite.** Expected: pass, Task 4 tests included.
- [ ] **Step 5: Commit** `Phone rules: reminders and calendar events`

---

### Task 6: Try the rules before the server

**Files:**
- Create: `MAIN/intent/CommandInterpreter.kt`
- Modify: `MAIN/ui/MainActivity.kt`
- Test: `TEST/intent/CommandInterpreterTest.kt`

**Interfaces:**
- Consumes: `PhoneRules.parse`, `IntentMapper.fromJson`, `BrainServerException`.
- Produces:
```kotlin
sealed class Interpretation {
    enum class Source { PHONE, SERVER }
    data class Understood(val action: ActionIntent, val source: Source) : Interpretation()
    data class NotUnderstood(val reason: String, val cause: Exception? = null) : Interpretation()
}
/** [askServer] returns the server's raw JSON; null when no server is configured. Blocking: call off the UI thread. */
class CommandInterpreter(private val askServer: ((String) -> String)?) {
    fun interpret(text: String, now: ZonedDateTime = ZonedDateTime.now()): Interpretation
}
```

`Understood` never carries `ActionIntent.Unknown`. Reasons, exactly:
- no rule, no server: `No simple command matched, and no server is set up (see Settings).`
- server says `Unknown`: `Didn't understand that command.`
- `BrainServerException`: `the server couldn't process that (<message>)`
- any other exception: `couldn't reach the server (<message>)`

- [ ] **Step 1: Write failing tests:** a rule match with `askServer = null` is `Understood(OpenApp("spotify"), PHONE)`; a rule match never calls the server (the fake calls `fail()`); an unmatched sentence reaches the server **verbatim** and a valid reply is `Understood(..., SERVER)`; one test for each of the four reasons, with `cause` set for the two exceptions; non-JSON from the server is `Didn't understand that command.`
- [ ] **Step 2: Run them.** Expected: compilation fails.
- [ ] **Step 3: Implement `CommandInterpreter`.**
- [ ] **Step 4: Wire `MainActivity.handleCommand`.**
  - Remove the early "server not configured" return. Pass `askServer = null` when `!settings.isConfigured`.
  - Interpret and execute on `Dispatchers.IO`, execution outside any network try/catch.
  - `Understood`: log `understood (phone): <action>` or `understood (server): <action>`, execute, log `did: <message>`, stop.
  - `NotUnderstood`: log `did: <reason>`, `Log.e` the cause if there is one, then the existing "sorry, could you say that again?" with the mic re-opened for a spoken command, still capped by `MAX_VOICE_RETRIES`. This includes the no-server case: per decision 2 it is "not understood", and a misheard command is worth repeating.
  - `updateServerStatus` with no server: `No server - simple commands only (add one in Settings)`.
  - Keep the comment explaining decision 2's two cases, shortened to fit the new shape.
- [ ] **Step 5: Run the full suite and `assembleDebug`.** Expected: both succeed.
- [ ] **Step 6: Commit** `Try the phone's rules before the server`

---

### Task 7: Docs match what was built

**Files:** Modify `design.txt`, `CLAUDE.md`, `SESSION_NOTES.md`.

- [ ] **Step 1: `design.txt`:** overview, the section 3 flow (rules first, server only on no match), components (`rules/`, `CommandInterpreter`), the section 5 notes on Unknown and no server, section 10 structure, section 11 coverage, section 12 (what the rules match never leaves the phone).
- [ ] **Step 2: `CLAUDE.md`:** decision 8 from "not built yet" to built, with where it lives, the safety rule behind `Title.isSafe`, the regex constraint, and the time defaults; decision 2 for the no-server case.
- [ ] **Step 3: `SESSION_NOTES.md`:** stage 1 done with the measured test counts, what was not checked on the phone, a phone checklist for stage 2, stage 2 as NEXT. Say plainly that nothing was tried on the phone.
- [ ] **Step 4: Commit** `Docs: stage 1 built, phone rules before the server`
