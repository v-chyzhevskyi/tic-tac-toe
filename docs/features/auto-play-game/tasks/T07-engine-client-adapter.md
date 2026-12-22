---
id: T07
title: "Call the engine through a RestClient adapter that classifies every outcome"
layer: "infra"
deps: ["T04"]
blocks: ["T10"]
acs: ["AC-07b", "AC-09"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/app/EnginePort.java", "session-service/src/main/java/com/tictactoe/session/adapters/out/engine/", "session-service/src/test/java/com/tictactoe/session/adapters/out/engine/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 50 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T07 — Call the engine through a RestClient adapter that classifies every outcome

## Place in the sequence

- **Blocked by:** T04 — Model the Session aggregate and its simulation-state machine · **Blocks:** T10 — Run each session's game on a virtual thread: create, choose, submit, record, pace · **Wave:** 2 (after T04).
- **Lane:** own lane.

## Why (user story)

> **As a** demo viewer
> **I want** a plain-language error when the game cannot continue
> **So that** I never watch a stuck board or a move made up on a player's behalf
>
> — `spec.md §4, US-04, verbatim` · full text: [spec.md](../spec.md)

The session's single door to the engine, turning every HTTP result into one of four outcomes the simulation loop can act on honestly.

## Inlined context

> - **Timeouts:** connect 500 ms, read 1 s (set on the `RestClient`).
> - **Retried:** connection failure, a read timeout, any 5xx. **Not retried:** 409 / 422, which end the session as errored at once and name the broken rule from the engine's Problem Detail, and 404, which ends it with "the game engine lost this game" (AC-09).
>
> — `adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md Decision outcome, timeouts + classification, verbatim` · full text: [0005-retry-engine-calls-within-a-5s-per-move-deadline.md](../adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md)

> ├── adapters/out/engine/ EngineClient (RestClient with timeouts) → maps responses to Confirmed | Refused(rule) |
>
> — `sad.md §5, adapters/out/engine, verbatim` · full text: [sad.md](../sad.md)

> **Hard rules:**
> - **Inter-service:** session → engine over `RestClient` with explicit timeouts and bounded retry with backoff. The engine never calls the session. The engine URL comes from `ENGINE_BASE_URL`.
>
> — `CLAUDE.md §Conventions, Inter-service, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

> The services share **no code** (ADR-0002). Each one owns its own DTOs.
>
> — `CLAUDE.md §Modules, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

> No shared code, so the compiler cannot catch a changed field or status code on the session's copy of the engine DTOs. Session slice tests pin the engine contract through WireMock.
>
> — `sad.md §11, contract drift risk, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

Calls (does not serve) the engine at `engine.base-url` (`ENGINE_BASE_URL`, existing `EngineProperties`):

- `POST /api/v1/games` → `201` `Game {id, …}` → **created(gameId)** · `5xx` → unavailable.
- `POST /api/v1/games/{gameId}/moves` body `{seq, player, cell {row, col}}` → `200` `MoveConfirmation {gameId, seq, player, cell, board[9], status, winner, winningLine, appliedAt}` → **confirmed**.
- `409` `game.sequence_conflict`, `422` `game.already_over|out_of_turn|cell_occupied|cell_off_board` → **refused(rule = Problem `type`, message = Problem `detail`)**.
- `404` `game.not_found` → **game lost**. `500` `game.internal_error`, no connection, read timeout → **unavailable**.

— `contracts/openapi.yaml, operationIds createGame/submitMove, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-07b (US-04) — error: the engine refuses a move

> **Given** a session is running
> **When** the engine refuses the session's move under a game rule or a move-number rule
> **Then** the session ends as errored at once (no retry), the demo viewer sees the broken rule named in plain language live, the board stays at the last confirmed move, and the strategy is never asked for a different move under the same move number; a failure of the engine itself (no connection, no answer in time, an internal engine failure) is not a refusal and is retried within the retry budget (AC-07, AC-08)
>
> — `spec.md §5, AC-07b, verbatim` · full text: [spec.md](../spec.md)

### AC-09 (US-04) — cross-context

> **Given** a session is running and the engine no longer knows that session's game (for example, it restarted and lost its in-memory state)
> **When** the session submits its next move
> **Then** the session ends as errored and the demo viewer is told "the game engine lost this game" — not a generic "not found"
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `EnginePort` in `app` (create game, submit move) returning a sealed outcome: created / confirmed / refused(rule, message) / game lost / unavailable — `session-service/src/main/java/com/tictactoe/session/app/EnginePort.java`
- [ ] Session-owned engine DTO copies + mapping to session domain types — `session-service/src/main/java/com/tictactoe/session/adapters/out/engine/`
- [ ] `EngineClient` on `RestClient` with connect 500 ms / read 1 s (constructor parameters; T12 wires the bean), exactly one HTTP attempt per call (the retry loop is T11's), `gameId` in MDC — `session-service/src/main/java/com/tictactoe/session/adapters/out/engine/EngineClient.java`
- [ ] `EngineClientTest` with WireMock (`Fault.CONNECTION_RESET_BY_PEER`, fixed delay > 1 s, 500, 409, 422, 404) — `session-service/src/test/java/com/tictactoe/session/adapters/out/engine/`

## Edge cases

| Case | Behaviour |
|---|---|
| Response after > 1 s | Unavailable (read timeout) |
| 409 / 422 | Refused with the engine's `type` and `detail`, verbatim |
| 404 on submit | Game lost — never surfaced as a generic "not found" (AC-09) |
| 400 from the engine | Not covered by ADR-0005 (it means the session sent a malformed move). Do not retry; ask the owner whether it maps to refused or a bug, don't guess |
| 200 with an unparseable body | Not pinned; treat as unavailable and log at WARN — confirm with ADR-0005 |

## Definition of Done

- [ ] An EngineClient test against WireMock maps 201/200 to created/confirmed, 409 and 422 to a refusal carrying the Problem type and detail, 404 to game-lost, and connection faults, read timeouts and 5xx to unavailable — one HTTP attempt per call.
- [ ] `EngineClientTest` passes for every row of the mapping above
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
