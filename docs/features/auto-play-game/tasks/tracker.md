# Tracker — auto-play-game

> Status of every task in the epic. `implement` updates `done` as it commits each task.
> States: `todo` · `in_progress` · `blocked` · `review` · `done`.

| # | Task | Layer | Owner | Estimate | Blocked by | Status |
|---|---|---|---|---|---|---|
| T01 | Implement the engine Game aggregate with sequenced, idempotent move checks | domain | candidate (take-home author) | M | — | done |
| T02 | Store games atomically and add the CreateGame, SubmitMove and GetGame use cases | infra | candidate (take-home author) | S | T01 | done |
| T03 | Serve the engine game API with RFC 9457 Problem Details | ports | candidate (take-home author) | M | T02 | done |
| T04 | Model the Session aggregate and its simulation-state machine | domain | candidate (take-home author) | M | — | todo |
| T05 | Implement the random and rule-based strategies and the strategy catalog | domain | candidate (take-home author) | S | T04 | todo |
| T06 | Implement the 5 s per-move RetryBudget with capped, jittered backoff | domain | candidate (take-home author) | S | — | todo |
| T07 | Call the engine through a RestClient adapter that classifies every outcome | infra | candidate (take-home author) | M | T04 | todo |
| T08 | Create, start and fetch sessions with an atomic running-session limit | app | candidate (take-home author) | M | T04, T05 | todo |
| T09 | Build the SessionFeed: replay-then-live fan-out under a per-session lock | app | candidate (take-home author) | M | T04 | todo |
| T10 | Run each session's game on a virtual thread: create, choose, submit, record, pace | app | candidate (take-home author) | M | T05, T07, T08, T09 | todo |
| T11 | End a session honestly on engine failure: bounded retry, refusals, lost game | app | candidate (take-home author) | M | T06, T10 | todo |
| T12 | Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor | wiring | candidate (take-home author) | S | T11 | todo |
| T13 | Serve the session REST API: strategies, create, start and details | ports | candidate (take-home author) | M | T12 | todo |
| T14 | Stream a session's moves over SSE with Last-Event-ID replay | ports | candidate (take-home author) | M | T13 | todo |
| T15 | Sweep expired sessions and games on offset retention timers in both services | app | candidate (take-home author) | M | T02, T12 | todo |
| T16 | Build SCR-01 on the game page: strategy pickers and Start (create, then start) | ui | candidate (take-home author) | M | T13 | todo |
| T17 | Build SCR-02 live view: replay, live moves, result and reconnect | ui | candidate (take-home author) | M | T14, T16 | todo |
| T18 | Show errored sessions and SCR-03 (session unavailable) on the game page | ui | candidate (take-home author) | S | T17 | todo |
| T19 | Pin engine-failure, retry and concurrency behaviour in session slice tests against WireMock | tests | candidate (take-home author) | M | T14 | todo |
| T20 | Prove a full automated game across both real services in the system test | tests | candidate (take-home author) | M | T03, T14 | todo |
| T21 | Close the engine port in Docker, update CI, and document run, test and limits in the README | docs | candidate (take-home author) | S | — | todo |

**Total:** 21 tasks, ~18 person-days (S = ½ day, M = 1 day).
