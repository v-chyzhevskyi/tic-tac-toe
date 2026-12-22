---
id: T03
title: "Serve the engine game API with RFC 9457 Problem Details"
layer: "ports"
deps: ["T02"]
blocks: ["T20"]
acs: ["AC-09", "AC-10", "AC-11", "AC-13", "AC-14", "AC-15"]
files_hint: ["engine-service/src/main/java/com/tictactoe/engine/adapters/in/web/", "engine-service/src/test/java/com/tictactoe/engine/adapters/in/web/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 83 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T03 — Serve the engine game API with RFC 9457 Problem Details

## Place in the sequence

- **Blocked by:** T02 — Store games atomically and add the CreateGame, SubmitMove and GetGame use cases · **Blocks:** T20 — Prove a full automated game across both real services in the system test · **Wave:** 3 (after T02).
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

The engine's HTTP face: the reviewer's view of a game (AC-15) and the exact status/Problem for every ruling, so the session can classify outcomes without guessing.

## Inlined context

> **Hard rule:**
> - **Errors:** typed domain exceptions → RFC 9457 Problem Details via one `@RestControllerAdvice` per service. Engine: an identical retry of an applied `seq` returns its original confirmation; 409 for a different cell under an applied `seq` or a gap in `seq`; 422 for an illegal move or a move after game over; 404 for an unknown game (feature ADR [auto-play-game/0003](docs/features/auto-play-game/adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md)). Never return a 200 that carries an error body.
>
> — `CLAUDE.md §Conventions, Errors, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

> One Problem `type` per broken rule, plus a plain-language `detail`. … SLF4J. `sessionId` and `gameId` in MDC, set … in the engine's controller.
>
> — `sad.md §8, Error handling (engine) + Logging, abridged` · full text: [sad.md](../sad.md)

> `cell.row` / `cell.col` are deliberately unbounded on the wire: an off-board value is a game rule (422), not a malformed request (AC-10). A first application and an identical retry return the **same** status and body.
>
> — `contracts/openapi.yaml submitMove description, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

Engine base `http://localhost:8081`, no auth.

- `POST /api/v1/games` (`createGame`, no body) → `201` `Game` + `Location: /api/v1/games/{gameId}` · `500` InternalError.
- `GET /api/v1/games/{gameId}` (`getGame`) → `200` `Game` · `404` GameNotFound.
- `POST /api/v1/games/{gameId}/moves` (`submitMove`) body `MoveSubmission {seq ≥ 1, player X|O, cell {row, col} unbounded ints}`, `additionalProperties: false` → `200` `MoveConfirmation` (applied **or** identical retry) · `400` · `404` · `409` · `422` · `500`.
- `Game {id, board, status, winner, winningLine, moves[{seq, player, cell}]}`; `MoveConfirmation {gameId, seq, player, cell, board, status, winner, winningLine, appliedAt}`; `Board` = 9 `Mark`s row-major (index = row × 3 + col); `winner`/`winningLine` null unless `WON`.

| Status | `type` | `code` | `detail` |
|---|---|---|---|
| 400 | `urn:tictactoe:problem:invalid-request` | `game.invalid_request` | The move must have a move number of 1 or more, a player and a cell. |
| 404 | `urn:tictactoe:problem:game-not-found` | `game.not_found` | No game with this id exists. |
| 409 | `urn:tictactoe:problem:sequence-conflict` | `game.sequence_conflict` | Each move number is accepted once and in order. |
| 422 | `urn:tictactoe:problem:game-already-over` | `game.already_over` | The game is already over. |
| 422 | `urn:tictactoe:problem:out-of-turn` | `game.out_of_turn` | It is not this player's turn: odd move numbers are X, even are O. |
| 422 | `urn:tictactoe:problem:cell-occupied` | `game.cell_occupied` | That cell is already taken. |
| 422 | `urn:tictactoe:problem:cell-off-board` | `game.cell_off_board` | That cell is outside the 3×3 board. |
| 500 | `about:blank` | `game.internal_error` | — |

Problem = RFC 9457 `{type, title, status, detail, code}`; `instance` is never sent.

— `contracts/openapi.yaml, operationIds createGame/getGame/submitMove + components Problem/Game/MoveConfirmation, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-09 (US-04) — cross-context

> **Given** a session is running and the engine no longer knows that session's game (for example, it restarted and lost its in-memory state)
> **When** the session submits its next move
> **Then** the session ends as errored and the demo viewer is told "the game engine lost this game" — not a generic "not found"
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

### AC-10 (US-05) — error

> **Given** a game is in progress
> **When** a move is submitted to an occupied cell, to a cell outside the board, or by the player whose turn it is not
> **Then** the engine refuses the move, names the rule it broke in plain language, and the board is unchanged
>
> — `spec.md §5, AC-10, verbatim` · full text: [spec.md](../spec.md)

### AC-11 (US-05) — domain invariant: no moves after the game is over

> **Given** a game has already been won or drawn
> **When** a further move is submitted for that game
> **Then** the engine refuses it, explaining that the game is already over, and the board and outcome are unchanged; an identical retry of a move that was already applied — including the move that ended the game — is not a further move and receives its original confirmation (AC-13), so only move numbers above the last confirmed one are refused as "game over"
>
> — `spec.md §5, AC-11, verbatim` · full text: [spec.md](../spec.md)

### AC-13 (US-06) — domain invariant: a move number is applied at most once

> **Given** a game whose last confirmed move is N, and move K (K ≤ N) was applied by the engine but its confirmation was lost to a timeout
> **When** the session sends move K again with the same cell
> **Then** the engine applies it only once, the retry receives the original confirmation — the board and game status as they were right after move K — and the session records move K exactly once
>
> — `spec.md §5, AC-13, verbatim` · full text: [spec.md](../spec.md)

### AC-14 (US-06) — domain invariant: moves are accepted once and in order

> **Given** a game whose last confirmed move is N
> **When** a move numbered N or lower arrives with a different cell from the one applied under that number, or a move numbered higher than N+1 arrives
> **Then** the engine refuses it, naming the rule "each move number is accepted once and in order", and the board is unchanged; the player of a move is fixed by its move number (odd numbers are X, even are O), so a move naming the other player is refused as out of turn (AC-10)
>
> — `spec.md §5, AC-14, verbatim` · full text: [spec.md](../spec.md)

### AC-15 (US-07) — happy path

> **Given** a session exists
> **When** a hiring reviewer asks for that session's details and, separately, for the engine's view of its game
> **Then** the reviewer sees the session's strategies, simulation state, the identifier of its game in the engine, board, game status and full move history in order, and the engine's view shows the same board and game status (for an errored session the engine may be at most one unconfirmed move ahead — §6 Integrity)
>
> — `spec.md §5, AC-15, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] Web DTO records (own copies, ADR-0002) + mapping from domain records — `engine-service/src/main/java/com/tictactoe/engine/adapters/in/web/`
- [ ] `GameController` for the three operations, `gameId` in MDC — `engine-service/src/main/java/com/tictactoe/engine/adapters/in/web/GameController.java`
- [ ] One `@RestControllerAdvice` mapping each typed exception and malformed input (missing field, wrong type, unknown player, `seq < 1`) to the table above — `engine-service/src/main/java/com/tictactoe/engine/adapters/in/web/`
- [ ] Slice test `GameControllerTest` (`@SpringBootTest(RANDOM_PORT)`) — `engine-service/src/test/java/com/tictactoe/engine/adapters/in/web/`

## Edge cases

| Case | Behaviour |
|---|---|
| `cell: {row: 5, col: 0}` | 422 `game.cell_off_board`, **not** 400 |
| `seq: 0`, missing `cell`, `player: "Z"`, unknown extra field | 400 `game.invalid_request` |
| Identical retry after the game was won | 200 with the original confirmation, body equal to the first (same `appliedAt`) |
| `gameId` that is not a UUID | Not pinned in the contract; prefer 404 `game.not_found` over a framework 400 body — confirm against openapi before choosing |
| Any error | `application/problem+json`, never a 200 carrying an error |

## Definition of Done

- [ ] An engine slice test (@SpringBootTest RANDOM_PORT) returns the contracted status, Problem type and code for every createGame/getGame/submitMove branch, and an identical retry returns a body equal to the first confirmation.
- [ ] `GameControllerTest` covers 201/200/400/404/409/422 incl. one case per 422 rule and the identical-retry body equality
- [ ] `getGame` returns board, status and moves equal to the applied moves (AC-15 engine side)
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
