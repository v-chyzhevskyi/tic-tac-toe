---
id: T04
title: "Model the Session aggregate and its simulation-state machine"
layer: "domain"
deps: []
blocks: ["T05", "T07", "T08", "T09"]
acs: ["AC-12", "AC-13", "AC-18"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/Session.java", "session-service/src/main/java/com/tictactoe/session/domain/ConfirmedMove.java", "session-service/src/main/java/com/tictactoe/session/domain/ErrorReason.java", "session-service/src/main/java/com/tictactoe/session/domain/SimulationState.java", "session-service/src/main/java/com/tictactoe/session/domain/StrategyName.java", "session-service/src/main/java/com/tictactoe/session/domain/Board.java", "session-service/src/main/java/com/tictactoe/session/domain/Cell.java", "session-service/src/main/java/com/tictactoe/session/domain/Player.java", "session-service/src/main/java/com/tictactoe/session/domain/Mark.java", "session-service/src/main/java/com/tictactoe/session/domain/GameStatus.java", "session-service/src/main/java/com/tictactoe/session/domain/SessionAlreadyStartedException.java", "session-service/src/test/java/com/tictactoe/session/domain/SessionTest.java", "session-service/src/test/java/com/tictactoe/session/domain/SessionFixtures.java", "session-service/src/test/java/com/tictactoe/session/domain/MutableClock.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 69 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T04 — Model the Session aggregate and its simulation-state machine

## Place in the sequence

- **Blocked by:** nothing (starts in wave 1) · **Blocks:** T05 — Implement the random and rule-based strategies and the strategy catalog, T07 — Call the engine through a RestClient adapter that classifies every outcome, T08 — Create, start and fetch sessions with an atomic running-session limit, T09 — Build the SessionFeed: replay-then-live fan-out under a per-session lock · **Wave:** 1 (no prerequisites).
- **Lane:** own lane.

## Why (user story)

> **As a** hiring reviewer
> **I want** the engine to be the only judge of whether a move is legal and how the game ended, with the session mirroring only what the engine confirmed
> **So that** I can verify that each piece of state has one owner
>
> — `spec.md §4, US-05, verbatim` · full text: [spec.md](../spec.md)

> **As a** hiring reviewer
> **I want** to fetch a session's details (strategies, simulation state, move history) and the engine's own view of its game
> **So that** I can check that both services agree without using the page
>
> — `spec.md §4, US-07, verbatim` · full text: [spec.md](../spec.md)

The session's own record of a game: only engine-confirmed moves, a simulation state kept apart from the game status, and "a session plays its game once".

## Inlined context

> **Constraints:** `FINISHED` is entered only when `gameStatus ∈ {WON, DRAW}`. `ERRORED` keeps `gameStatus`
>
> — `data-model.md §Entities, Session constraints, verbatim` · full text: [data-model.md](../data-model.md)

> | `confirmedMoves` | `List<ConfirmedMove>` | 0..9 entries, entry `i` has `seq == i + 1`. Append-only. Appended only from an engine confirmation (AC-12) | Recording `K` when `K ≤ size` and `(seq, cell)` match is a no-op, which keeps a duplicate confirmation from adding a row (AC-13) |
>
> — `data-model.md §Entities, Session.confirmedMoves, verbatim` · full text: [data-model.md](../data-model.md)

> ├── domain/              Session (aggregate: id, strategy per player, SimulationState CREATED|RUNNING|FINISHED|ERRORED,
> │                        gameId, confirmed moves, last board + game status, error reason, timestamps),
> │                        ConfirmedMove, ErrorReason, RetryBudget (ADR-0005), typed exceptions
> │                        (unknown strategy, session limit reached, already started, session not found)
>
> — `sad.md §5, session domain/ block, verbatim` · full text: [sad.md](../sad.md)

> **Hard rules:**
> domain/            pure Java records/enums/rules. No Spring imports.
>
> — `CLAUDE.md §Package layout, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

> The services share **no code** (ADR-0002). Each one owns its own DTOs.
>
> — `CLAUDE.md §Modules, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes — in-memory records only.

| Field | Type | Constraints |
|---|---|---|
| `id` | `UUID` | key, `UUID.randomUUID()` by the session, immutable |
| `strategyX`, `strategyO` | `StrategyName` | not null, on the catalog allow-list, immutable |
| `state` | `SimulationState` (CREATED\|RUNNING\|FINISHED\|ERRORED) | only `CREATED → RUNNING → FINISHED \| ERRORED`; `CREATED → RUNNING` is a compare-and-set (AC-18) |
| `gameId` | `UUID` | null until the engine game exists; once set, immutable; may stay null for an `ERRORED` session (AC-07c) |
| `lastBoard`, `gameStatus`, `winner`, `winningLine` | own `Board`, `GameStatus`, `Player`, `List<Cell>` | from the last confirmation; `winner`/`winningLine` **iff** `WON` |
| `error` | `ErrorReason {kind ENGINE_UNAVAILABLE\|GAME_LOST\|RULE_REFUSED, message, rule}` | **iff** `ERRORED`; `rule` **iff** `RULE_REFUSED`; fixed messages "The game engine is unavailable." / "The game engine lost this game." |
| `createdAt`, `startedAt`, `endedAt` | `Instant` | `startedAt` **iff** not CREATED; `endedAt` **iff** FINISHED/ERRORED |
| `ConfirmedMove` | `seq`, `player`, `cell`, `confirmedAt` | `seq` 1..9 = list position + 1 |

— `data-model.md §Entities, Session aggregate, abridged` (messages from `contracts/events.md §Event: errored`) · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-12 (US-05) — cross-context

> **Given** a session is playing its game through the engine
> **When** a move is proposed by an automated player's strategy
> **Then** the session records and shows the move only after the engine confirms it, the game status shown (in progress / won / draw) always equals the engine's game status, the session's simulation state (created / running / finished / errored) is shown separately and for an errored session may legitimately differ from the game status, and once the engine declares a win or draw the session finishes and makes no further moves
>
> — `spec.md §5, AC-12, verbatim` · full text: [spec.md](../spec.md)

### AC-13 (US-06) — domain invariant: a move number is applied at most once

> **Given** a game whose last confirmed move is N, and move K (K ≤ N) was applied by the engine but its confirmation was lost to a timeout
> **When** the session sends move K again with the same cell
> **Then** the engine applies it only once, the retry receives the original confirmation — the board and game status as they were right after move K — and the session records move K exactly once
>
> — `spec.md §5, AC-13, verbatim` · full text: [spec.md](../spec.md)

### AC-18 (US-07) — domain invariant: a session plays its game once

> **Given** a session whose simulation state is running, finished or errored (only a created session can be started)
> **When** a simulation of that session is requested again
> **Then** the system refuses, explaining that a session plays its game only once, and the existing game is untouched
>
> — `spec.md §5, AC-18, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] Session-owned copies of `Player`, `Mark`, `GameStatus`, `Cell`, `Board`; `StrategyName`, `SimulationState` — `session-service/src/main/java/com/tictactoe/session/domain/`
- [ ] `ConfirmedMove`, `ErrorReason` (factories for the three kinds) — `session-service/src/main/java/com/tictactoe/session/domain/`
- [ ] `Session`: create, start (refuse unless CREATED → `SessionAlreadyStartedException`), attach game id once, record a confirmed move (idempotent on matching `(seq, cell)`), finish on WON/DRAW, error with a reason — `session-service/src/main/java/com/tictactoe/session/domain/Session.java`
- [ ] `SessionFixtures` + `MutableClock` (test-only) and `SessionTest` — `session-service/src/test/java/com/tictactoe/session/domain/`

## Edge cases

| Case | Behaviour |
|---|---|
| Record move K again with the same cell | No-op, still one row for K (AC-13) |
| Record move K ≤ size with a different cell, or K > size + 1 | Not reachable when the engine is the authority; refuse with an `IllegalStateException` (programming error) — never append |
| Start a RUNNING / FINISHED / ERRORED session | `SessionAlreadyStartedException`, session unchanged (AC-18) |
| Error while the game is in progress | `state = ERRORED`, `gameStatus` stays `IN_PROGRESS` (AC-12) |
| Any transition out of FINISHED / ERRORED | Refused |

## Definition of Done

- [ ] Session unit tests show CREATED→RUNNING→FINISHED|ERRORED is the only path, a second start is refused, a repeated confirmation of move K adds no row, and an errored session keeps the last confirmed game status.
- [ ] `SessionTest` covers every transition, the idempotent record and the errored-keeps-status rule
- [ ] No Spring imports under `session/domain`
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
