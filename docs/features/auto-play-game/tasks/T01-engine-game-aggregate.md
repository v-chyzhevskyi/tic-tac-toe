---
id: T01
title: "Implement the engine Game aggregate with sequenced, idempotent move checks"
layer: "domain"
deps: []
blocks: ["T02"]
acs: ["AC-10", "AC-11", "AC-13", "AC-14"]
files_hint: ["engine-service/src/main/java/com/tictactoe/engine/domain/", "engine-service/src/test/java/com/tictactoe/engine/domain/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 76 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T01 — Implement the engine Game aggregate with sequenced, idempotent move checks

## Place in the sequence

- **Blocked by:** nothing (starts in wave 1) · **Blocks:** T02 — Store games atomically and add the CreateGame, SubmitMove and GetGame use cases · **Wave:** 1 (no prerequisites).
- **Lane:** own lane.

## Why (user story)

> **As a** hiring reviewer
> **I want** the engine to be the only judge of whether a move is legal and how the game ended, with the session mirroring only what the engine confirmed
> **So that** I can verify that each piece of state has one owner
>
> — `spec.md §4, US-05, verbatim` · full text: [spec.md](../spec.md)

> **As a** hiring reviewer
> **I want** a move retried after a timeout to land at most once and never to fail a healthy game
> **So that** I can trust the system over an unreliable network
>
> — `spec.md §4, US-06, verbatim` · full text: [spec.md](../spec.md)

The pure rules: the board, the ADR-0003 ordered move checks, and the win/draw ruling — the only code in the system that decides whether a move is legal and how a game ended.

## Inlined context

> 1. `seq ≤ N` and the same player and cell as the move applied under `seq` → **success**, with the original confirmation: the board and game status right after move `seq`, rebuilt from moves 1..`seq`.
> 2. `seq ≤ N` with a different cell → **409**, rule "each move number is accepted once and in order".
> 3. The game is won or drawn and `seq > N` → **422**, rule "the game is already over" (AC-11).
> 4. `seq > N + 1` → **409**, rule "each move number is accepted once and in order".
> 5. `seq = N + 1`: a player that does not match the parity (odd = X, even = O), an occupied cell or an off-board cell → **422**, naming the broken rule (AC-10, AC-14).
> 6. Otherwise → apply the move, decide the status (in progress / won with winner and winning line / draw), return the confirmation.
>
> — `adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md Decision outcome, ordered checks, verbatim` · full text: [0003-replay-the-original-confirmation-for-an-identical-move-retry.md](../adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md)

> ├── domain/              Game (aggregate: id, applied moves, status, outcome, timestamps), Board, Player (X|O),
> │                        Cell, MoveConfirmation, GameStatus (IN_PROGRESS|WON|DRAW), the ordered move checks
> │                        (ADR-0003), typed rule exceptions (occupied, off-board, out of turn, game over,
> │                        sequence conflict) + GameNotFound
>
> — `sad.md §5, engine domain/ block, verbatim` · full text: [sad.md](../sad.md)

> Game rules live only in `engine-service/domain`.
>
> — `sad.md §5, rule ownership, abridged` · full text: [sad.md](../sad.md)

> **Hard rule:**
> domain/            pure Java records/enums/rules. No Spring imports.
>
> — `CLAUDE.md §Package layout, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes — in-memory Java records only (`data-model.md` stages no SQL). Records this task adds:

| Record | Field | Type | Constraints |
|---|---|---|---|
| `Game` (root) | `id` | `UUID` | key, `UUID.randomUUID()` by the engine, immutable |
| | `appliedMoves` | `List<AppliedMove>` | 0..9 entries, entry `i` has `seq == i + 1`, append-only |
| | `createdAt` / `lastActivityAt` | `Instant` | from `Clock`; `lastActivityAt` = last move's `appliedAt`; a replayed identical retry does **not** update it |
| `AppliedMove` | `seq`, `player`, `cell`, `confirmation` | `int`, `Player`, `Cell`, `MoveConfirmation` | `player == playerOf(seq)`; confirmation built once, never rebuilt |
| `MoveConfirmation` | `gameId`, `seq`, `player`, `cell`, `board`, `status`, `winner`, `winningLine`, `appliedAt` | | `winner` not null **iff** `WON`; `winningLine` exactly 3 cells **iff** `WON` |
| value types | `Player` (X\|O), `Mark` (X, O, EMPTY), `GameStatus` (IN_PROGRESS\|WON\|DRAW), `Cell(row, col)`, `Board` (9 marks, row-major, immutable, `with(cell, player)`) | | `0 ≤ row, col ≤ 2`; an off-board wire value is refused as a typed rule exception **before** a `Cell` is built |

Derived, not stored: `board()`, `status()` / `winner()` / `winningLine()` from the last confirmation; `lastSeq()` = `appliedMoves.size()`; `playerOf(seq)` = X when odd, O when even.

— `data-model.md §Entities, Engine aggregate — Game, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface. (T03 maps the five typed rule exceptions + `GameNotFound` to RFC 9457 responses.)

## Acceptance criteria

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

## Checklist

- [ ] Value types `Player`, `Mark`, `GameStatus`, `Cell`, `Board` (immutable, `with(cell, player)`) — `engine-service/src/main/java/com/tictactoe/engine/domain/`
- [ ] `MoveConfirmation` and `AppliedMove` records with compact-constructor invariants — `engine-service/src/main/java/com/tictactoe/engine/domain/`
- [ ] Outcome evaluation: the 8 lines → `WON` + winner + winning line; 9 moves and no line → `DRAW` — `engine-service/src/main/java/com/tictactoe/engine/domain/`
- [ ] `Game` aggregate: create (id, `createdAt`), derived accessors, and one submit method that runs the ADR-0003 checks in order and either returns the stored confirmation (identical retry, nothing changes), throws a typed rule exception, or appends the move — `engine-service/src/main/java/com/tictactoe/engine/domain/Game.java`
- [ ] Typed exceptions: cell occupied, cell off board, out of turn, game already over, sequence conflict, plus `GameNotFound` (thrown by T02) — `engine-service/src/main/java/com/tictactoe/engine/domain/`
- [ ] `GameFixtures` (`newGame`, `withMoves`, `xWinsTopRow`, `draw`) built through the real submit path + unit tests — `engine-service/src/test/java/com/tictactoe/engine/domain/`

## Edge cases

| Case | Behaviour |
|---|---|
| Identical retry of the move that won the game (`seq = N`, same cell) | Original confirmation (status `WON`), not "game over" — check 1 runs before check 3 (AC-11) |
| `seq ≤ N`, different cell | Sequence-conflict exception, board unchanged (AC-14) |
| Game won/drawn and `seq > N + 1` | Game-already-over exception — check 3 runs before the gap check 4 |
| `seq = N + 1`, player not matching parity | Out-of-turn exception (AC-10, AC-14) |
| `seq = N + 1`, row or col outside 0..2 | Cell-off-board exception; no `Cell` is constructed |
| `seq ≤ N`, same cell, but the other player named | **Not pinned upstream:** ADR-0003 check 1 says "same player and cell", `data-model.md` compares `(seq, cell)`, AC-14 says a move naming the other player is refused as out of turn. Ask the owner before coding; do not pick silently |
| Identical retry | `lastActivityAt` unchanged (nothing applied) |

## Definition of Done

- [ ] Engine domain unit tests pass for every ADR-0003 ordered check (incl. an identical retry of the game-winning move), for win and draw detection, and the domain package has no Spring imports.
- [ ] `GameTest` (and friends) cover every ADR-0003 check in order, incl. the retry of the winning move, a win on each line type and a draw
- [ ] No `org.springframework` import anywhere under `engine/domain`
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
