---
id: T20
title: "Prove a full automated game across both real services in the system test"
layer: "tests"
deps: ["T03", "T14"]
blocks: []
acs: ["AC-05", "AC-12", "AC-15", "AC-19"]
files_hint: ["system-tests/src/test/java/com/tictactoe/system/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 54 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T20 — Prove a full automated game across both real services in the system test

## Place in the sequence

- **Blocked by:** T03 — Serve the engine game API with RFC 9457 Problem Details, T14 — Stream a session's moves over SSE with Last-Event-ID replay · **Blocks:** nothing · **Wave:** 9 (after T03, T14).
- **Lane:** own lane.

## Why (user story)

> **As a** hiring reviewer
> **I want** one command to start the whole system and one command to run every test, including a full automated game across both services, with no extra infrastructure
> **So that** I can judge the work in a single sitting
>
> — `spec.md §4, US-08, verbatim` · full text: [spec.md](../spec.md)

The one test that shows the whole system working the way the reviewer will run it.

## Inlined context

>   - System test: subscribes to the stream, computes receipt time − `confirmedAt` for every `move` event and asserts p95 ≤ 500 ms. It also asserts elapsed time per game ≤ 15 s and the first move ≤ 2 s.
>
> — `sad.md §10, QG-3 system test, verbatim` · full text: [sad.md](../sad.md)

>   - System test: after each game, the session's details and the engine's game view show the same board and status (AC-15).
>
> — `sad.md §10, QG-1 system test, verbatim` · full text: [sad.md](../sad.md)

> | Live delay p95 from one game's ≤ 9 samples is statistically weak | Low | `plan-tests` aggregates samples across several system-test games, or asserts the stricter "every move ≤ 500 ms" | candidate (take-home author) |
>
> — `sad.md §11, live-delay sample risk, verbatim` · full text: [sad.md](../sad.md)

> the full automated game test across both services passes 20 of 20 consecutive CI runs, before submission.
>
> — `spec.md §7, KPI full-game test stability, abridged` · full text: [spec.md](../spec.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

- Session: `POST /api/v1/sessions` → `POST …/{id}/start` (202) → `GET …/{id}/events` (SSE `move` with `confirmedAt`, then `finished`) → `GET /api/v1/sessions/{id}` (`SessionDetails`).
- Engine: `GET /api/v1/games/{gameId}` (`Game {board, status, winner, winningLine, moves}`).

— `contracts/openapi.yaml, operationIds createSession/startSimulation/streamSessionEvents/getSession/getGame, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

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

### AC-15 (US-07) — happy path

> **Given** a session exists
> **When** a hiring reviewer asks for that session's details and, separately, for the engine's view of its game
> **Then** the reviewer sees the session's strategies, simulation state, the identifier of its game in the engine, board, game status and full move history in order, and the engine's view shows the same board and game status (for an errored session the engine may be at most one unconfirmed move ahead — §6 Integrity)
>
> — `spec.md §5, AC-15, verbatim` · full text: [spec.md](../spec.md)

### AC-19 (US-08) — happy path

> **Given** a clean checkout of the repository and only the prerequisites listed in the README
> **When** a hiring reviewer runs the single documented start command and, separately, the single documented test command
> **Then** the game page opens and Start plays a game to its result, and every test passes — including a full automated game across both services — without a container runtime
>
> — `spec.md §5, AC-19, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] Reuse `ServiceProcess` / the existing `SystemSmokeTest` boot pattern — `system-tests/src/test/java/com/tictactoe/system/`
- [ ] `FullGameSystemTest`: several games (e.g. rule-based vs random, rule-based vs rule-based), an SSE reader recording receipt times
- [ ] Timing assertions (game ≤ 15 s, first move ≤ 2 s, live delay) and the session-vs-engine agreement check

## Edge cases

| Case | Behaviour |
|---|---|
| rule-based vs rule-based | Always a draw (accepted, SAD §11) — assert DRAW |
| Few live-delay samples | Aggregate across games or assert every move ≤ 500 ms |
| Flakiness | No fixed sleeps; wait on events with timeouts |

## Definition of Done

- [ ] The system test boots both bootJars, plays several games to WON or DRAW over HTTP + SSE, asserts per game ≤ 15 s and first move ≤ 2 s, live delay ≤ 500 ms (p95 across all samples), and that session details equal the engine's game view, all under ./gradlew build without Docker.
- [ ] `FullGameSystemTest` passes under `./gradlew build`
- [ ] Full `./gradlew build` stays ≤ 3 min locally
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
