## Summary

Two Spring Boot services play Tic Tac Toe against each other automatically, and one page shows the game
live. The engine service is the only authority on the board and the result. The session service runs
each game in the background, retries engine calls within a 5 s budget per move, and streams confirmed
moves to the page over SSE, replaying them on every reconnect. See
[spec](docs/features/auto-play-game/spec.md) and the
[changelog](docs/features/auto-play-game/_ship/changelog.md).

## Acceptance criteria

- AC-01: Start creates a session and starts it at once; the first move shows within 2 s ✓
- AC-02: an unknown strategy creates no session; the reply lists the offered strategies ✓
- AC-03: the running-session limit (100) refuses Start with "try again shortly" ✓
- AC-04: sessions are independent; no move crosses from one to another ✓
- AC-05: moves show in order; the game ends with a win (winner and line) or a draw within 15 s ✓
- AC-06: reload or reconnect replays moves 1..N with no gaps or duplicates, then continues live ✓
- AC-07: the retry budget runs out → errored, a plain-language reason, no move made up ✓
- AC-07b: an engine rule refusal → errored at once, the rule named, no retry ✓
- AC-07c: engine down at Start → the session starts, then errors with "the game engine is unavailable" ✓
- AC-08: a short outage (under the budget) → the game continues with no error and no missing or doubled move ✓
- AC-09: the engine lost the game (404) → "the game engine lost this game" ✓
- AC-10: occupied cell, cell off the board, out of turn → refused, rule named, board unchanged ✓
- AC-11: no moves after game over; an identical retry of the final move gets its original confirmation ✓
- AC-12: the session records only moves the engine confirmed; the game status always equals the engine's ✓
- AC-13: an identical retry of an applied move gets its original confirmation and is applied once ✓
- AC-14: a different cell under an applied number, or a gap → 409; the other player → 422 out of turn ✓
- AC-14b: of two concurrent submissions of N+1, exactly one takes effect ✓
- AC-15: session details and the engine's view of the game agree ✓
- AC-16: unknown, made-up and expired ids get the same 404; sessions are never listed ✓
- AC-17: the page has no control for placing a move; a move from anyone but the session's players is refused ✓
- AC-18: a session plays its game only once (409 on a second start) ✓
- AC-19: one start command, one test command, no container runtime needed ✓

## Design

- Spec: `docs/features/auto-play-game/spec.md`
- Architecture: `docs/features/auto-play-game/sad.md` (C4, §6 runtime flows 1–8)
- Decisions: `docs/features/auto-play-game/adr/` (ADR-0001..0007, all Accepted). The key ones:
  - 0003: an identical retry gets the original confirmation
  - 0005: a 5 s retry deadline per move
  - 0006: confirmed moves are replayed on every SSE subscription
- Data model: `docs/features/auto-play-game/data-model.md` (in memory, no migration)
- API: `docs/features/auto-play-game/contracts/openapi.yaml`, `contracts/events.md`
- UX: `docs/features/auto-play-game/ux-flows.md`, `screens.md` (SCR-01..03)
- Test plan: `docs/features/auto-play-game/test-plan.md`

## Tasks (SDD-Task trailers)

| Task | Commit | |
|---|---|---|
| T01 | 4ad359a | engine Game aggregate with sequenced, idempotent move checks |
| T02 | 56720e3 | store games atomically; CreateGame, SubmitMove, GetGame |
| T03 | c191aa7 | engine game API with RFC 9457 Problem Details |
| T04 | c8d6f3d | Session aggregate and its simulation-state machine |
| T05 | 8bfa07d | random and rule-based strategies, strategy catalog |
| T06 | c9261d1 | 5 s per-move RetryBudget with capped, jittered backoff |
| T07 | a0a333b | engine RestClient adapter that classifies every outcome |
| T08 | 6359af0 | create/start/fetch sessions, atomic running-session limit |
| T09 | c6aa787 | SessionFeed: replay-then-live fan-out |
| T10 | c8cad00 | the simulation loop: create, choose, submit, record, pace |
| T11 | c9010b2 | end a session honestly on engine failure |
| T12 | 980adfd | wire the session service |
| T13 | a377785 | session REST API |
| T14 | 7575fbf | SSE stream with Last-Event-ID replay |
| T15 | 2f99578 | retention sweeps on offset timers |
| T16 | d286493 | SCR-01 strategy pickers and Start |
| T17 | b7cc1e0 | SCR-02 live view: replay, live moves, result, reconnect |
| T18 | 03ac079 | errored sessions and SCR-03 |
| T19 | b8fecb1 | slice tests: engine failure, retry, concurrency |
| T20 | 0b188a8 | system tests: full games across both real services |
| T21 | 79b2a5b | engine port closed in Docker, CI, README |
| T22 | aa296ce | review fix: no retry attempt straddles the 5 s deadline |
| T23 | 2fe0c0f | review fix: an expired session id gets the same 404 |
| T24 | 4d82e93 | review fix: name the winner on the winning move |
| T25 | c9f952c | review fix: keep gameId in MDC after each engine call |
| T26 | bb699b7 | review fix: classify the remaining engine 4xx consistently |
| T27 | def754c | review fix: close an SSE stream quietly on emitter timeout |
| T28 | f85a4c2 | review fix: adapters depend on no config |
| T29 | 21b94a9 | docs brought in line with the code |
| T30 | 9fe18f8 | re-review doc follow-ups R-01..R-04 |

Reviews: `docs/features/auto-play-game/_review/review-2026-12-22.md` (F-01..F-14, all resolved) and
`review-2026-12-22-2.md` (R-01..R-04, docs only, addressed in T30).

Also in this PR, outside the task list:
- 65ca4aa adds a `justfile` and a README section that lists its recipes:
  - `check` (lint + test), `install`, `test`, `lint`, `fmt`;
  - `run` (`./run.sh`) and `up` (`docker compose up --build`).
- `just` is optional. Every recipe wraps a command the README already documents, so the prerequisites stay a JDK 21 only (AC-19).

## Verification

- `./gradlew build --rerun-tasks` → BUILD SUCCESSFUL in 2m 41s: 308 tests, 0 failures, 0 skipped.
  That covers:
  - unit tests;
  - service slice tests (the session service against a WireMock engine);
  - system tests (both real bootJars);
  - page tests (Playwright, headless Chromium).
- Lint: `spotlessCheck` green, as part of the build.
- Ran the feature with `./run.sh` (both real services) and checked these ACs over HTTP:
  - **AC-01 / AC-05:** create → start returned 202 in 4 ms. Move 1 arrived over SSE at 0.15 s, then about 1 move per second. X won on the anti-diagonal at 4.3 s. The `finished` event names the winner and the line.
  - **AC-02:** strategy `minimax` → 422 `session.unknown_strategy`, `availableStrategies: [random, rule-based]`.
  - **AC-06:** reconnecting to the finished session replayed ids 1–5 plus `finished`, then closed. `Last-Event-ID: 3` replayed only 4, 5 and `finished`.
  - **AC-15:** session details (FINISHED, WON, X, 5 moves) and `GET /games/{gameId}` returned the same board.
  - **AC-18:** a second start → 409 "A session plays its game only once."
  - **AC-16:** a random UUID and `not-a-uuid` got byte-identical 404 bodies. The events and start endpoints also return 404 for an unknown id. `GET /sessions` → 405.
  - **AC-13 / AC-11 / AC-14:** sent directly to the engine, against the finished game:
    - identical retry of seq 3 → 200 with the original confirmation (board right after move 3, IN_PROGRESS);
    - identical retry of the final seq 5 → its original WON confirmation;
    - seq 3 with another cell → 409 `game.sequence_conflict`;
    - seq 4 naming X → 422 `game.out_of_turn`;
    - seq 6 → 422 `game.already_over`;
    - the board was unchanged afterwards.
  - **AC-07c:** with the engine process killed, Start → 202, then `errored` at 5.06 s with `ENGINE_UNAVAILABLE`, "The game engine is unavailable.", and no moves.
- Not run here: `docker compose up --build`. Per CLAUDE.md, it is verified in CI only. AC-03, AC-04, AC-08, AC-09 and AC-14b were not run by hand; slice and system tests cover them.

## Operational notes

- Migration: none (in-memory state, repo ADR-0003). A restart loses all sessions and games.
- Config:
  - `ENGINE_BASE_URL` (session → engine);
  - `simulation.*` in the session service's `application.yml`: pace, limit, retry, timeouts, retention;
  - the engine port is not published in `docker-compose.yml`.
- Rollback: revert the merge.

🤖 Generated with [Claude Code](https://claude.com/claude-code)
