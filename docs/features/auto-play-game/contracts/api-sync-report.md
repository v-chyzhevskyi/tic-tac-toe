---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: M
---

# API sync report — auto-play-game

**Inputs read:** `data-model.md` (present), `sad.md` §6 (8 flows, `target_surfaces: [backend-service, web-frontend]`),
`spec.md` §4/§5 (US-01..09, AC-01..19), ADR-0003/0005/0006/0007, `ux-flows.md`, `CONTEXT.md`, `architecture-map.md`.
**Size/route:** M / standard (from `.size` / `.route`).
**Interface kind:** HTTP/REST from `target_surfaces` (`backend-service`) → `openapi.yaml`. The SSE push makes
the flows async → `events.md`. The `web-frontend` surface (the game page) consumes the session's API and
authors no contract.
**Lint:** `spectral lint` with `spectral:oas` → 0 errors, 4 warnings (`info-contact`, plus `MoveEvent` /
`FinishedEvent` / `ErroredEvent` "unused". `events.md` references these, which is intended).

## Decisions taken at this stage (owner, 2026-12-22)

| # | Decision | Resolution |
|---|---|---|
| D-1 | Error body | RFC 9457 Problem Details + a `code` extension (`module.error_name`). Follows the repo convention (CLAUDE.md, architecture-map §Conventions) and keeps the skill's neutral code. No `instance` (AC-16) |
| D-2 | Status mapping | Owner rule: **business-rule error → 422, resource-state conflict → 409**, malformed request → 400. So `session.limit_reached` and `session.unknown_strategy` → 422, and `session.already_started` → 409. The engine keeps ADR-0003 (409 sequence conflict, 422 game rules, 404 unknown game), which already fits this rule |
| D-3 | Malformed-request 400 | **Accepted** as a sequence gap. Transport-level validation, not a domain flow (see back-feed) |
| D-4 | Strategy catalog | **Added** `GET /api/v1/strategies`, so the page reads the allow-list instead of hardcoding it (US-01, AC-02, StrategyCatalog) |
| D-5 | Assignment endpoints | **Added** the assignment's own paths as aliases of the same operations: no `/api/v1` prefix, `/games/{id}/move`, `/sessions/{id}/simulate`. `seq` is optional (omitted = the next move, not safe to resend), and create needs no body (default rule-based for X, random for O) |

**Upstream TBDs closed here** (each is an `<!-- TBD (api) -->` marker in `data-model.md`. Remove the
markers when that file is next touched. This skill does not edit sources):
- Cell wire encoding → `{row, col}`, zero-based.
- Engine Problem type URIs → `urn:tictactoe:problem:<rule>` (`sequence-conflict`, `game-already-over`,
  `out-of-turn`, `cell-occupied`, `cell-off-board`, `game-not-found`, …).
- Strategy wire ids → `random`, `rule-based`.

**Deviations from the skill defaults:**
- No `BearerAuth`, global `security: []`. Authentication is a spec §3 non-goal (§6.1).
- No `Idempotency-Key`. A move is idempotent by `(gameId, seq)`, and ADR-0003 rejected a key cache (option 3).
  `createGame` is deliberately non-idempotent (orphan game accepted, SAD §11 / ADR-0007).
- No cursor pagination, because there are no list endpoints. Sessions are never listed (AC-16).
- Problem Details instead of `{code, message, details?}` (D-1, repo convention).
- camelCase field names (Jackson default, Java records). The repo has no snake_case convention.

## A. Field origins

| schema_path | origin | confidence |
|---|---|---|
| createGame → Game.id | data-model.md → Game.id (UUID, engine-generated) | high |
| getGame.gameId (path) | data-model.md → Game.id | high |
| Game.board | data-model.md → derived `board()` = last confirmation.board (Board: 9 Mark, row-major) | high |
| Game.status | data-model.md → derived `status()` (GameStatus enum) | high |
| Game.winner | data-model.md → derived `winner()` (not null iff WON) | high |
| Game.winningLine | data-model.md → derived `winningLine()` (3 cells iff WON) | high |
| Game.moves[] | data-model.md → Game.appliedMoves (0..9, contiguous) | high |
| AppliedMove.seq / player / cell | data-model.md → AppliedMove.seq (1..9) / player / cell | high |
| submitMove.seq | data-model.md → AppliedMove.seq; request is `minimum: 1` only, > N+1 is a rule (409) | high |
| submitMove.player | data-model.md → AppliedMove.player (Player enum) | high |
| submitMove.cell.row / col | data-model.md → Cell (row, col); unbounded on the wire by design (AC-10, data-model §Cell note) | high |
| MoveConfirmation.gameId / seq / player / cell | data-model.md → MoveConfirmation.* | high |
| MoveConfirmation.board / status / winner / winningLine | data-model.md → MoveConfirmation.* (iff constraints) | high |
| MoveConfirmation.appliedAt | data-model.md → MoveConfirmation.appliedAt (Instant) | high |
| listStrategies.strategies[] | data-model.md → StrategyName / StrategyCatalog keys (`random`, `rule-based`) | high |
| createSession.strategyX / strategyO | data-model.md → Session.strategyX / strategyO (StrategyName) | high |
| SessionDetails.id | data-model.md → Session.id | high |
| SessionDetails.state | data-model.md → Session.state (SimulationState enum) | high |
| SessionDetails.gameId | data-model.md → Session.gameId (nullable UUID) | high |
| SessionDetails.board | data-model.md → Session.lastBoard | high |
| SessionDetails.gameStatus / winner / winningLine | data-model.md → Session.gameStatus / winner / winningLine | high |
| SessionDetails.moves[] | data-model.md → Session.confirmedMoves | high |
| ConfirmedMove.seq / player / cell / confirmedAt | data-model.md → ConfirmedMove.* | high |
| SessionDetails.error | data-model.md → Session.error (iff ERRORED) | high |
| SessionError.kind / message / rule | data-model.md → ErrorReason.kind / message / rule | high |
| MoveEvent.* | data-model.md → ConfirmedMove.* + Session.gameStatus; event shape from ADR-0006 | high |
| FinishedEvent.* | data-model.md → Session.gameStatus (WON/DRAW) / winner / winningLine | high |
| ErroredEvent | data-model.md → ErrorReason | high |
| streamSessionEvents.Last-Event-ID | ADR-0006 (SSE id = seq); data-model ConfirmedMove.seq | high |
| Problem.type / title / status / detail | RFC 9457 (repo convention); `type` = ErrorReason.rule source | high |
| Problem.code | derived (neutral `module.error_name` convention, D-1) | medium |
| Problem.availableStrategies | spec AC-02 ("tells … which strategies are available") + StrategyCatalog | medium |
| Location headers | derived (HTTP 201 convention) | medium |

**Not exposed, on purpose:** `Game.createdAt`, `Game.lastActivityAt`, `Session.createdAt`, `startedAt` and
`endedAt`. They are retention clocks (ADR-0007) that no AC reads, so leaving them out of the contract is safe.

## B. Drift checklist

1. **Endpoint ↔ data-model** *(core)*: ✓ Every operation reads or writes an aggregate. `createGame`,
   `submitMove` and `getGame` use `Game`. `createSession`, `getSession`, `startSimulation` and
   `streamSessionEvents` use `Session`. `listStrategies` uses StrategyCatalog (a code-level allow-list named
   in data-model §Session value types, with no stored entity).
2. **Error code ↔ repo error definition** *(core)*: ✓ (proposal). **No error registry found**, because the
   services are empty scaffolds. The 13 codes in `Problem.code`'s enum are the contract's proposal. Each one
   maps to a typed exception that SAD §5 names (occupied, off-board, out of turn, game over, sequence
   conflict, GameNotFound; unknown strategy, session limit reached, already started, session not found), plus
   two `invalid_request` codes and `game.internal_error`. Reconcile when the `@RestControllerAdvice` classes
   exist.
3. **Validation ↔ constraint** *(core)*: ✓ with one deliberate looseness. `Cell` (responses) carries
   `0..2`, as in data-model. `CellInput` (request) is unbounded on purpose. Data-model says an off-board wire
   value is refused as a typed rule exception before a `Cell` is built (AC-10 → 422). The stricter bound would
   turn that into a 400 and break AC-10. `SessionCreate.strategy*` is a free string for the same reason
   (AC-02 → 422 with the list). `seq` uses `minimum: 1` with no maximum, because a value above N+1 falls to the
   409 / 422 rules. The `seq 1..9` bound holds on every response shape.
4. **OpenAPI ↔ sequence** *(supporting)*: ✓

   | §6 flow / branch | Contract |
   |---|---|
   | CF1 create → start → follow → create game → submit loop → move / finished events | `createSession` 201 → `startSimulation` 202 → `streamSessionEvents` → `createGame` 201 → `submitMove` 200 → `move` / `finished` |
   | CF2 no connection / timeout / internal failure, retried | `submitMove` 500 (+ transport failures), retried per ADR-0005 |
   | CF2 budget spent / rule refusal / unknown game | `errored` with `ENGINE_UNAVAILABLE` / `RULE_REFUSED` (from 409 / 422) / `GAME_LOST` (from 404) |
   | CF3 unknown session / replay / running / finished / errored | `streamSessionEvents` 404 / replay after `Last-Event-ID` / live `move` / `finished` / `errored` |
   | Flow 4 strategy not offered / limit reached / accepted | `createSession` 422 `session.unknown_strategy` / 422 `session.limit_reached` / 201 then `startSimulation` 202 |
   | Flow 5 engine down at Start | `startSimulation` 202 regardless; `createGame` retried; `errored` `ENGINE_UNAVAILABLE` |
   | Flow 6 unknown / identical retry / different cell / game over / gap / rule / apply | `submitMove` 404 / 200 (original) / 409 / 422 / 409 / 422 / 200 |
   | Flow 7 lost confirmation, identical retry | `submitMove` 200 with the same body |
   | Flow 8 details unknown / exists / engine view / start again unknown / already started | `getSession` 404 / 200, `getGame` 200, `startSimulation` 404 / 409 |

### Back-feed (coverage cross-check)

- **Every §5 AC → ≥1 operation / response:** ✓
  AC-01 `createSession`+`startSimulation`+`move` · AC-02 422 `unknown_strategy` + `listStrategies` · AC-03 422
  `limit_reached` · AC-04 independent `createSession` / per-session stream · AC-05 `move` + `finished` · AC-06
  `streamSessionEvents` replay + terminal events · AC-07 `errored` ENGINE_UNAVAILABLE · AC-07b `errored`
  RULE_REFUSED from `submitMove` 409/422 · AC-07c `startSimulation` 202 + `errored` · AC-08 `submitMove` retry
  → 200 · AC-09 `submitMove` 404 → `errored` GAME_LOST · AC-10 `submitMove` 422 (out_of_turn, cell_occupied,
  cell_off_board) · AC-11 422 `already_over` after the replay check · AC-12 `SessionDetails.state` vs
  `gameStatus`, `move` only after confirmation · AC-13 `submitMove` 200 original confirmation · AC-14 409
  `sequence_conflict` · AC-14b one atomic check, 200 / 409 · AC-15 `getSession` + `getGame` · AC-16 identical
  `SessionNotFound` on details / start / stream, no list operation · AC-17 **absence**: the session API has
  no operation that places a move (verify by asserting no such path exists) · AC-18 `startSimulation` 409 ·
  AC-19 non-runtime (start / test commands).
- **Every operation → a §4 story + ≥1 AC:** ✓ `createGame` (US-01/US-05, AC-01, AC-07c) · `getGame` (US-07,
  AC-15) · `submitMove` (US-05/US-06, AC-09..14b) · `listStrategies` (US-01, AC-02) · `createSession` (US-01,
  AC-01..04) · `getSession` (US-07, AC-15, AC-16) · `startSimulation` (US-01/US-07, AC-01, AC-07c, AC-18) ·
  `streamSessionEvents` (US-02/US-03/US-04, AC-05, AC-06, AC-07*, AC-16).
- **Every §6 alt-branch → a response:** ✓ (table above).
- **Sequence gaps (responses with no §6 branch):**
  - `400 game.invalid_request` / `400 session.invalid_request` (malformed body). **Accepted** (D-3):
    framework-level validation, not a domain flow.
  - `listStrategies` has no §6 flow. **Accepted** (D-4): a read-only catalog fetch on page load, with no
    branches.

### Follow-ups (non-blocking)

- Remove the three `<!-- TBD (api) -->` markers in `data-model.md` now that they are fixed here (see above).
- `ux-flows.md` / SCR-01 can now say that the pickers are filled from `GET /api/v1/strategies`. Pick that up at `screens`.
- Wire `spectral lint docs/features/*/contracts/openapi.yaml` into CI when convenient. It was run ad hoc here.
- AC-17's "no move-placing operation" check belongs to `plan-tests`: a slice test asserting `POST
  /api/v1/sessions/{id}/moves` (or any such route) returns 404 / 405.
