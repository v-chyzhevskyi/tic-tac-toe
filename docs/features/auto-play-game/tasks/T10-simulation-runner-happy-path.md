---
id: T10
title: "Run each session's game on a virtual thread: create, choose, submit, record, pace"
layer: "app"
deps: ["T05", "T07", "T08", "T09"]
blocks: ["T11"]
acs: ["AC-01", "AC-05", "AC-12"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java", "session-service/src/main/java/com/tictactoe/session/app/Pacer.java", "session-service/src/test/java/com/tictactoe/session/app/SimulationRunnerTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 50 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T10 — Run each session's game on a virtual thread: create, choose, submit, record, pace

## Place in the sequence

- **Blocked by:** T05 — Implement the random and rule-based strategies and the strategy catalog, T07 — Call the engine through a RestClient adapter that classifies every outcome, T08 — Create, start and fetch sessions with an atomic running-session limit, T09 — Build the SessionFeed: replay-then-live fan-out under a per-session lock · **Blocks:** T11 — End a session honestly on engine failure: bounded retry, refusals, lost game · **Wave:** 4 (after T05, T07, T08, T09).
- **Lane:** shares `session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java`, `session-service/src/test/java/com/tictactoe/session/app/SimulationRunnerTest.java` with T11 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** each confirmed move to appear on the board one at a time at a watchable pace, with a move log and the current status
> **So that** I can follow the game to its win or draw
>
> — `spec.md §4, US-02, verbatim` · full text: [spec.md](../spec.md)

The background loop that plays a whole game at a watchable pace and records only what the engine confirmed.

## Inlined context

> **Chosen:** option 1. Start atomically moves the session from `created` to `running` (refusing any other state, AC-18), then hands the session to a virtual-thread executor and returns. The loop:
>
> 1. Create the game in the engine, under the retry budget (ADR-0005). The game is created **lazily, inside the loop**, so Start never waits for the engine, and an unreachable engine ends the session as errored only after the budget is spent (AC-07c).
> 2. For `seq` = 1, 2, …: ask the player's strategy for a cell, given the board from the last engine confirmation. Submit the move under the retry budget. On confirmation, record the move and publish it (ADR-0006). If the engine reports won or draw, finish. Otherwise wait for the pace interval (move 1 is played immediately).
>
> — `adr/0004-run-each-simulation-on-its-own-virtual-thread.md Decision outcome, verbatim` · full text: [0004-run-each-simulation-on-its-own-virtual-thread.md](../adr/0004-run-each-simulation-on-its-own-virtual-thread.md)

> Waiting goes through an injected `Pacer` and all time reads go through an injected `Clock`, so tests run the loop without real sleeps. Option 2 spreads one game across callbacks and turns retry into state. With virtual threads, blocking costs almost nothing, so that complexity buys nothing here.
>
> — `adr/0004-run-each-simulation-on-its-own-virtual-thread.md Decision outcome, test seams, verbatim` · full text: [0004-run-each-simulation-on-its-own-virtual-thread.md](../adr/0004-run-each-simulation-on-its-own-virtual-thread.md)

> | Game duration, healthy system | ≤ 15 s from Start to result (≤ 9 moves) at the default pace of ≈ 1 s per move; pace configurable 0.5–2 s by the operator in the session service's configuration (the demo viewer does not choose it); the pace applies between moves only — move 1 is played as soon as the simulation starts (timing targets in §5 and §7 apply at the default pace) | system test asserts elapsed time per game |
>
> — `spec.md §6, Game duration, verbatim` · full text: [spec.md](../spec.md)

> SLF4J with `sessionId` / `gameId` in MDC. One INFO line per session transition (created, running, finished with the result, errored with the reason, plus the duration). One line per confirmed move with its `confirmedAt` time.
>
> — `sad.md §7, Monitoring — Logs, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes. Writes these `Session` fields through `SessionRepository` updates: `gameId`, `confirmedMoves` (+`confirmedAt` from `Clock`), `lastBoard`, `gameStatus`, `winner`, `winningLine`, `state` → FINISHED, `endedAt`.

— `data-model.md §Entities, Session, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface. Calls `EnginePort` (T07) create game / submit move.

## Acceptance criteria

### AC-01 (US-01) — happy path

> **Given** a demo viewer on the game page has chosen the rule-based strategy for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** the system creates a new session with those strategies and starts its simulation straight away (creating a session and starting its simulation are two distinct steps; Start performs both), the page starts following that session without waiting for the game to finish, and, at the default pace, the first confirmed move appears within 2 seconds
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

### AC-05 (US-02) — happy path

> **Given** a demo viewer is following a running session
> **When** the automated players play the game out
> **Then** each confirmed move appears on the board and in the move log in order (move number, player, cell), the status reads "in progress" until the end, and the game ends with either a win (naming the winner and the winning line) or a draw, within 15 seconds of pressing Start at the default pace
>
> — `spec.md §5, AC-05, verbatim` · full text: [spec.md](../spec.md)

### AC-12 (US-05) — cross-context

> **Given** a session is playing its game through the engine
> **When** a move is proposed by an automated player's strategy
> **Then** the session records and shows the move only after the engine confirms it, the game status shown (in progress / won / draw) always equals the engine's game status, the session's simulation state (created / running / finished / errored) is shown separately and for an errored session may legitimately differ from the game status, and once the engine declares a win or draw the session finishes and makes no further moves
>
> — `spec.md §5, AC-12, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `Pacer` port (pause for a duration) — `session-service/src/main/java/com/tictactoe/session/app/Pacer.java`
- [ ] `SimulationRunner` implements `SimulationLauncher`: submits the loop to an injected `Executor` (the virtual-thread executor is wired in T12) — `session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java`
- [ ] Loop: create game → attach `gameId`; for seq 1..: player = X if odd; strategy picks from `lastBoard`; submit; on confirmed → record + publish via `SessionFeed`; WON/DRAW → finish + publish `finished`; else pause for the pace
- [ ] MDC `sessionId` / `gameId` on the loop thread; INFO per transition and per confirmed move
- [ ] `SimulationRunnerTest` with fake `EnginePort`, fake `Pacer`, `MutableClock` — `session-service/src/test/java/com/tictactoe/session/app/SimulationRunnerTest.java`
- [ ] Non-confirmed outcomes are T11's: leave them failing loudly here (e.g. `IllegalStateException`), not silently ignored

## Edge cases

| Case | Behaviour |
|---|---|
| Move 1 | Played immediately; no pace wait before it |
| Final move (WON/DRAW) | No pace wait after it; `finished` follows the last `move` |
| Game status shown | Always the confirmation's status — never computed by the session (AC-12) |
| Pace | A plain `Duration` parameter (default 1 s comes from T12) |

## Definition of Done

- [ ] A SimulationRunner unit test with a scripted fake EnginePort and a recording fake Pacer plays an X-win and a draw to FINISHED, publishes one move event per confirmation in order then finished, plays move 1 without a wait and waits exactly moves−1 times.
- [ ] `SimulationRunnerTest` happy-path cases pass (X wins, draw, pacing count, event order, slot released on finish)
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
