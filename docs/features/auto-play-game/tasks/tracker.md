# Tracker — auto-play-game

> Status of every task in the epic. `implement` updates `done` as it commits each task.
> States: `todo` · `in_progress` · `blocked` · `review` · `done`.

| # | Task | Layer | Owner | Estimate | Blocked by | Status |
|---|---|---|---|---|---|---|
| T01 | Implement the engine Game aggregate with sequenced, idempotent move checks | domain | candidate (take-home author) | M | — | done |
| T02 | Store games atomically and add the CreateGame, SubmitMove and GetGame use cases | infra | candidate (take-home author) | S | T01 | done |
| T03 | Serve the engine game API with RFC 9457 Problem Details | ports | candidate (take-home author) | M | T02 | done |
| T04 | Model the Session aggregate and its simulation-state machine | domain | candidate (take-home author) | M | — | done |
| T05 | Implement the random and rule-based strategies and the strategy catalog | domain | candidate (take-home author) | S | T04 | done |
| T06 | Implement the 5 s per-move RetryBudget with capped, jittered backoff | domain | candidate (take-home author) | S | — | done |
| T07 | Call the engine through a RestClient adapter that classifies every outcome | infra | candidate (take-home author) | M | T04 | done |
| T08 | Create, start and fetch sessions with an atomic running-session limit | app | candidate (take-home author) | M | T04, T05 | done |
| T09 | Build the SessionFeed: replay-then-live fan-out under a per-session lock | app | candidate (take-home author) | M | T04 | done |
| T10 | Run each session's game on a virtual thread: create, choose, submit, record, pace | app | candidate (take-home author) | M | T05, T07, T08, T09 | done |
| T11 | End a session honestly on engine failure: bounded retry, refusals, lost game | app | candidate (take-home author) | M | T06, T10 | done |
| T12 | Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor | wiring | candidate (take-home author) | S | T11 | done |
| T13 | Serve the session REST API: strategies, create, start and details | ports | candidate (take-home author) | M | T12 | done |
| T14 | Stream a session's moves over SSE with Last-Event-ID replay | ports | candidate (take-home author) | M | T13 | done |
| T15 | Sweep expired sessions and games on offset retention timers in both services | app | candidate (take-home author) | M | T02, T12 | done |
| T16 | Build SCR-01 on the game page: strategy pickers and Start (create, then start) | ui | candidate (take-home author) | M | T13 | done |
| T17 | Build SCR-02 live view: replay, live moves, result and reconnect | ui | candidate (take-home author) | M | T14, T16 | done |
| T18 | Show errored sessions and SCR-03 (session unavailable) on the game page | ui | candidate (take-home author) | S | T17 | done |
| T19 | Pin engine-failure, retry and concurrency behaviour in session slice tests against WireMock | tests | candidate (take-home author) | M | T14 | done |
| T20 | Prove a full automated game across both real services in the system test | tests | candidate (take-home author) | M | T03, T14 | done |
| T21 | Close the engine port in Docker, update CI, and document run, test and limits in the README | docs | candidate (take-home author) | S | — | done |
| T22 | Never let a retry attempt straddle the 5 s deadline, so the final attempt always starts at it | domain | candidate (take-home author) | S | T06, T11, T19 | done |
| T23 | Pin that an expired session id gets the same 404 as an unknown one | tests | candidate (take-home author) | S | T15 | done |
| T24 | Name the winner on the winning move in the live view | ui | candidate (take-home author) | S | T17 | done |
| T25 | Keep gameId in the simulation thread's MDC after each engine call | infra | candidate (take-home author) | S | T07, T10 | done |
| T26 | Classify engine answers to create-game and malformed requests consistently | infra | candidate (take-home author) | S | T07, T11 | done |
| T27 | Close an SSE stream quietly when its emitter times out | ports | candidate (take-home author) | S | T14 | done |
| T28 | Remove single-sample timing asserts and the adapter's dependency on config | tests | candidate (take-home author) | S | T13, T14 | done |
| T29 | Bring the contract, tracker, screens, README and test plan in line with the code | docs | candidate (take-home author) | S | T22, T26 | done |
| T30 | Bring the SAD, ADR-0005, data model, contract, tracker and README in line with the code | docs | candidate (take-home author) | S | T26, T29 | done |

**Total:** 30 tasks (T22–T29 are review follow-ups from `_review/review-2026-12-22.md`, T30 from `_review/review-2026-12-22-2.md`), ~22.5 person-days (S = ½ day, M = 1 day).

## Edits outside a task's `files_hint`

Recorded after review (`_review/review-2026-12-22.md` F-11; T26–T29 added after re-review R-03 in `_review/review-2026-12-22-2.md`). No test was weakened in any of them.

- **T19** (`b8fecb1`, layer `tests`) changed production code in `SessionStreamController`: an opening keep-alive comment that commits the SSE response at once. It is really a follow-up fix to **T14**, which owns the stream; `SessionStreamControllerTest` was adjusted to skip that comment and its heartbeat test now checks both comments.
- **T15** (`2f99578`) changed `app/SessionFeed.java`, to close a removed session's followers.
- **T21** (`79b2a5b`) changed `CLAUDE.md` (documents the page-component test tier) and `session-service/build.gradle.kts` (the `installPlaywrightBrowsers` task CI runs).
- **T22** (`aa296ce`) changed `SimulationRunnerTest`, only to pass `RetryBudget`'s new constructor argument.
- **T26** (`bb699b7`) changed app-layer production code outside its adapter-only hint: `app/EngineOutcome.java` gained the sealed case `Rejected`, and `app/SimulationRunner.java` ends the session on it at once as `ENGINE_UNAVAILABLE`, with a new case in `SimulationRunnerTest`.
- **T27** (`def754c`) added `simulation.stream-timeout` to `SimulationProperties` and `application.yml`, so the stream timeout can be reached in a test. It also passed that timeout through `adapters/in/web/StreamSettings.java` and `config/SessionConfig.java`, and added `SessionStreamTimeoutTest` (its hint named `SessionStreamControllerTest`).
- **T28** (`f85a4c2`) created `adapters/in/web/StreamSettings.java` (the value object the stream controller now takes instead of `SimulationProperties`) and `AdaptersLayeringTest` (a guard that no adapter imports `config`).
- **T29** (`21b94a9`) also edited ADR-0005, to state that an attempt which could still be running at the deadline is not made (T22).

