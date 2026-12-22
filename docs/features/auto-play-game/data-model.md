---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
---

# Data model — auto-play-game

> **Store:** in-memory only. Each service keeps one `ConcurrentHashMap` behind a repository port and
> updates it with an atomic `compute` per aggregate (project [ADR-0003](../../adr/0003-in-memory-state.md),
> `architecture-map.md` §Persistence). There is **no database and no migration tool**
> (`migration_tool: ""`), so this feature stages **no `.up.sql` / `.down.sql`**. The tables below describe
> Java records and fields, not DB columns. Types are Java types. "Index" means a map key or an in-memory
> structure that serves a concrete query.
>
> **Conventions followed (from the architecture, not invented here):** `UUID.randomUUID()` ids generated
> by the owning service. Moves keyed `(gameId, seq)` with `seq` from 1. Hard delete by the retention sweep
> (ADR-0007), with no soft delete and no tombstone, because an expired id must look like one that never
> existed (AC-16). Audit fields are the timestamps that a requirement reads (retention, live delay), read
> from the injected `Clock`. `domain` records have no Spring imports. Invariants are enforced in the
> record's compact constructor and in the aggregate's methods. No shared code: the session keeps its own
> copies of `Board`, `Player`, `Cell` and `GameStatus` (project ADR-0002).

## ER diagram

```mermaid
erDiagram
    GAME ||--o{ APPLIED_MOVE : "holds, seq 1..9"
    APPLIED_MOVE ||--|| MOVE_CONFIRMATION : "stores its original"
    SESSION ||--o{ CONFIRMED_MOVE : "records, seq 1..9"
    SESSION }o..o| GAME : "refers to by gameId, cross-service, no FK"

    GAME {
        uuid id PK
        list appliedMoves "ordered, index = seq - 1"
        instant createdAt
        instant lastActivityAt "retention clock"
    }
    APPLIED_MOVE {
        int seq PK "1..9, unique within its game"
        enum player "X if seq odd, O if even"
        cell cell
    }
    MOVE_CONFIRMATION {
        uuid gameId FK
        int seq FK
        enum player
        cell cell
        board board "right after this move"
        enum status "IN_PROGRESS, WON, DRAW"
        enum winner "null unless WON"
        cells winningLine "null unless WON"
        instant appliedAt
    }
    SESSION {
        uuid id PK
        string strategyX "from StrategyCatalog"
        string strategyO "from StrategyCatalog"
        enum state "CREATED, RUNNING, FINISHED, ERRORED"
        uuid gameId "null until the engine game exists"
        list confirmedMoves "ordered, index = seq - 1"
        board lastBoard "from the last confirmation"
        enum gameStatus "mirror of the engine"
        enum winner "null unless WON"
        cells winningLine "null unless WON"
        enum errorKind "null unless ERRORED"
        string errorMessage "null unless ERRORED"
        instant createdAt
        instant startedAt
        instant endedAt "retention clock"
    }
    CONFIRMED_MOVE {
        int seq PK "1..9, unique within its session"
        enum player
        cell cell
        instant confirmedAt "SSE confirmedAt, live delay"
    }
```

## Entities

Two aggregate roots, one per service: **Game** in `engine-service` and **Session** in `session-service`
(SAD §5). Every other record is a value object that lives inside its root and is never stored or looked up
on its own. The only link between the roots is `Session.gameId`, a plain value that crosses a process
boundary. It has no referential integrity: the engine may lose the game (restart, AC-09), and an orphan game
may exist with no session (SAD §11). Both are expected states.

### Engine aggregate — `Game` (`engine-service/…/engine/domain/`)

#### `Game` (aggregate root)

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `UUID` | key, `UUID.randomUUID()` by the engine, immutable | Returned by create game. The session stores it as `gameId` |
| `appliedMoves` | `List<AppliedMove>` | 0..9 entries. Entry `i` has `seq == i + 1` (contiguous, no gaps). Append-only | The single source of truth for the game. Never reordered or edited |
| `createdAt` | `Instant` | not null, set once | From `Clock` |
| `lastActivityAt` | `Instant` | not null, `≥ createdAt`. Equals `createdAt` until the first move, then the last move's `appliedAt` | ADR-0007: the game is removed 25 min after this. A replayed identical retry does **not** update it (nothing was applied) |

**Derived, not stored** (one source of truth, so nothing can drift):
- `board()`: the last applied move's `confirmation.board`, or an empty board.
- `status()` / `winner()` / `winningLine()`: from the last confirmation, or `IN_PROGRESS` / null / null.
- `lastSeq()` (`N` in the spec): `appliedMoves.size()`.
- `playerOf(seq)`: `X` when `seq` is odd, `O` when it is even (AC-14).

**Aggregate root:** root.
**Access patterns:** get by id (create, submit move, get game, AC-15) → map key `games[id]`. Find
applied move `K` for the identical-retry check (AC-13, Flow 6) → `appliedMoves.get(K - 1)`, O(1). Retention
sweep → full scan (see Indexes).
**Constraints:** every submission runs the ADR-0003 ordered checks **inside one `compute(id, …)`**: unknown →
other player under an applied `seq` → identical retry → different cell under an applied `seq` → game over and `K > N` → `K > N + 1` → wrong player,
occupied or off-board → append. Concurrent submissions of the same `seq` therefore serialize (AC-14b). Once
`status != IN_PROGRESS`, no move is ever appended (AC-11).

#### `AppliedMove` (value, inside `Game`)

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `seq` | `int` | 1..9, unique within its game (it is the list position) | |
| `player` | `Player` (`X`\|`O`) | `== playerOf(seq)` | Stored even though it can be derived, because a confirmation returns it and a check compares it |
| `cell` | `Cell` | on the board, empty before this move | The player is checked first: another player under an applied `seq` is refused as out of turn (422), whatever the cell. The identical-retry check then compares `(seq, cell)`. The player is fixed by `seq` |
| `confirmation` | `MoveConfirmation` | not null, built once when the move is applied, never rebuilt | Replayed verbatim on an identical retry (AC-13) |

**Aggregate root:** `Game`.

#### `MoveConfirmation` (value, inside `AppliedMove`)

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `gameId` | `UUID` | `== Game.id` | |
| `seq` | `int` | `== AppliedMove.seq` | |
| `player` | `Player` | `== AppliedMove.player` | |
| `cell` | `Cell` | `== AppliedMove.cell` | |
| `board` | `Board` | the board right after this move | An immutable snapshot (9 cells, at most 9 small objects per game) |
| `status` | `GameStatus` (`IN_PROGRESS`\|`WON`\|`DRAW`) | not null | |
| `winner` | `Player` | not null **iff** `status == WON` | |
| `winningLine` | `List<Cell>` | exactly 3 cells **iff** `status == WON`, otherwise null | |
| `appliedAt` | `Instant` | not null | From `Clock`. Becomes `Game.lastActivityAt` |

**Aggregate root:** `Game`. This is the engine's response body for a move, before mapping to the web DTO.

#### Shared engine value types

| Type | Shape | Constraints |
|---|---|---|
| `Player` | enum `X`, `O` | X moves first (`seq` 1) |
| `GameStatus` | enum `IN_PROGRESS`, `WON`, `DRAW` | |
| `Cell` | record `(int row, int col)` | `0 ≤ row, col ≤ 2`. An off-board value from the wire is refused as a typed rule exception (AC-10) before a `Cell` is built. The wire encoding (row/col or index 0..8) is chosen at `api` <!-- TBD (api): wire encoding of a cell --> |
| `Board` | record over 9 `Mark` (`X`, `O`, `EMPTY`), row-major | Immutable. `with(cell, player)` returns a new board |

### Session aggregate — `Session` (`session-service/…/session/domain/`)

#### `Session` (aggregate root)

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `UUID` | key, `UUID.randomUUID()` by the session, immutable | Unguessable (122 random bits). The only way to reach a session (AC-16) |
| `strategyX` | `StrategyName` | not null, on the `StrategyCatalog` allow-list, immutable | Validated before the session exists (AC-02) |
| `strategyO` | `StrategyName` | same as `strategyX` | |
| `state` | `SimulationState` (`CREATED`\|`RUNNING`\|`FINISHED`\|`ERRORED`) | Transitions only `CREATED → RUNNING → FINISHED \| ERRORED`. `CREATED → RUNNING` is a compare-and-set inside `compute` (AC-18) | |
| `gameId` | `UUID` | null while `CREATED`, and while `RUNNING` before the engine game is created. Once set, immutable | May stay null for an `ERRORED` session when the engine was down at Start (AC-07c) |
| `confirmedMoves` | `List<ConfirmedMove>` | 0..9 entries, entry `i` has `seq == i + 1`. Append-only. Appended only from an engine confirmation (AC-12) | Recording `K` when `K ≤ size` and `(seq, cell)` match is a no-op, which keeps a duplicate confirmation from adding a row (AC-13) |
| `lastBoard` | `Board` (the session's own copy) | the board of the last confirmation, or empty | What the strategy reads to pick a cell. Shown in details (AC-15) |
| `gameStatus` | `GameStatus` (own copy) | equals the last confirmation's status, or `IN_PROGRESS` | Shown separately from `state` (AC-12) |
| `winner` | `Player` | not null **iff** `gameStatus == WON` | |
| `winningLine` | `List<Cell>` | 3 cells **iff** `gameStatus == WON` | Sent on the `finished` event |
| `error` | `ErrorReason` | not null **iff** `state == ERRORED` | |
| `createdAt` | `Instant` | not null | ADR-0007: a never-started session is removed 15 min after this |
| `startedAt` | `Instant` | not null **iff** `state != CREATED` | |
| `endedAt` | `Instant` | not null **iff** `state ∈ {FINISHED, ERRORED}` | ADR-0007: removed 20 min after this |

**Aggregate root:** root.
**Access patterns:** get by id (details, start, stream subscription, the loop's own updates) → map key
`sessions[id]`. Replay after `Last-Event-ID = L` (ADR-0006) → `confirmedMoves.subList(L, size)`, O(1) to
locate. Running-session limit (AC-03) → the active-slot counter (see Indexes). Retention sweep → full scan.
There is **no** list or search access, by design (AC-16).
**Constraints:** `FINISHED` is entered only when `gameStatus ∈ {WON, DRAW}`. `ERRORED` keeps `gameStatus`
as last confirmed, so it may legitimately read `IN_PROGRESS` (AC-12). No transition leaves `FINISHED` or `ERRORED`.

#### `ConfirmedMove` (value, inside `Session`)

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `seq` | `int` | 1..9, unique within its session (it is the list position) | The SSE event `id` (ADR-0006) |
| `player` | `Player` | from the confirmation | |
| `cell` | `Cell` | from the confirmation | |
| `confirmedAt` | `Instant` | not null, from the session `Clock` when the confirmation arrives | Carried on the `move` event to measure live delay (spec §6, SAD §8 Observability) |

**Aggregate root:** `Session`.

#### `ErrorReason` (value, inside `Session`)

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `kind` | enum `ENGINE_UNAVAILABLE`, `GAME_LOST`, `RULE_REFUSED` | not null | Budget spent (AC-07, AC-07c), or at once on any other engine 4xx (a malformed move, or any 4xx to create a game); engine 404 (AC-09); engine 409/422 to a move (AC-07b) |
| `message` | `String` | not null, plain language, no stack trace and no internal ids | Fixed text for the first two kinds. For `RULE_REFUSED`, the engine's rule `detail`. Repeated unchanged on reconnect (AC-06) |
| `rule` | `String` | not null **iff** `kind == RULE_REFUSED` | The engine's Problem `type` for the broken rule. The exact values are fixed at `api` <!-- TBD (api): engine Problem type URIs --> |

#### Session value types

| Type | Shape | Constraints |
|---|---|---|
| `StrategyName` | record `(String value)` | Must be a key of `StrategyCatalog` (code, not data): `random`, `rule-based`. The exact wire ids are fixed at `api` <!-- TBD (api): strategy wire ids --> |
| `SimulationState` | enum `CREATED`, `RUNNING`, `FINISHED`, `ERRORED` | |
| `Player`, `GameStatus`, `Cell`, `Board` | session-owned copies of the engine shapes above | No shared code (project ADR-0002) |

**Not part of the stored model:** the `SessionFeed` subscriber registry and per-session lock (ADR-0006)
and the `RetryBudget` (ADR-0005) are runtime state of a live simulation. They are not kept in the repository
and they are gone when the session ends.

## Indexes

Each row is a structure that serves a concrete query from a SAD §6 flow or an ADR. There are no secondary
indexes: the queries are by id, by position in a ≤ 9-element list, or a periodic sweep over a small map.

| Index | Columns | Query it serves |
|---|---|---|
| `games` map key | `Game.id` | Engine: create, submit move K (Flow 6, the per-game atomic `compute`), get game (Flow 8, AC-15). Unknown key → 404 (AC-09) |
| `Game.appliedMoves` position | `seq - 1` | Engine: "is move K already applied, and with which cell?" for the identical-retry / conflict checks (Flow 6, Flow 7, AC-13, AC-14) |
| `sessions` map key | `Session.id` | Session: get details (Flow 8), start (Flow 4, compare-and-set), subscribe to the stream (Critical flow 3), the loop's record-and-publish (Critical flow 1). Unknown key → the single unknown-session response (AC-16) |
| `Session.confirmedMoves` position | `seq - 1` | Session: replay the moves after `Last-Event-ID` (Critical flow 3, ADR-0006), record move K once (Flow 7) |
| active-slot counter (`AtomicInteger` in `InMemorySessionRepository`) | count of sessions in `CREATED` or `RUNNING` | Session: "is the running-session limit (100) reached?" as one atomic check-and-reserve on create (Flow 4, AC-03, R-2). Released exactly once, inside the same `compute` that moves a session to `FINISHED` / `ERRORED` or removes a never-started session. This avoids a scan of the map on every Start |

**Considered and rejected:** a time-ordered secondary index for the retention sweeps (SAD §6 "Flagged for
data-model"). Each sweep runs every 60 s over the whole map. The session map holds at most 100 live entries
plus those that ended in the last ~21 min. At ~10 s per game, that is a worst case of roughly 12,600 entries,
and scanning that many entries once a minute costs on the order of a millisecond. The engine map is similar,
plus orphans. An index would add a second structure to keep consistent under `compute` and buy nothing.
Each removal re-checks its condition inside `compute` (returning `null` removes the entry), so a session
started at the 15-minute boundary is never swept while it becomes `RUNNING`.

## Test fixtures

Plain Java builders in each service's `src/test/java/…/domain/` (no Spring, per the unit tier). No
personal data exists in this model (spec §6.1), so there is nothing to anonymize.

- `GameFixtures.newGame(Clock)`: an empty `IN_PROGRESS` game with a fixed id.
- `GameFixtures.withMoves(Cell... cells)`: a game with moves applied in order through the real `Game.apply`, so every confirmation is genuine. Includes ready-made `xWinsTopRow()` and `draw()` sequences.
- `SessionFixtures.created(strategyX, strategyO, Clock)`, `.running(...)`, `.withConfirmedMoves(int n)`, `.finished(GameStatus)`, `.errored(ErrorReason)`: sessions in every simulation state, built through the aggregate's own transitions.
- `MutableClock` (one per service, test-only): a `Clock` the test advances, for retention (R-1) and the `RetryBudget` (ADR-0005).
