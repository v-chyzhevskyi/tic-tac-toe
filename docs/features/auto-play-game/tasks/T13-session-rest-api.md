---
id: T13
title: "Serve the session REST API: strategies, create, start and details"
layer: "ports"
deps: ["T12"]
blocks: ["T14", "T16"]
acs: ["AC-01", "AC-02", "AC-03", "AC-15", "AC-16", "AC-17", "AC-18"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/adapters/in/web/SessionController.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/dto/", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/ProblemDetailsAdvice.java", "session-service/src/test/java/com/tictactoe/session/adapters/in/web/SessionControllerTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 80 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T13 — Serve the session REST API: strategies, create, start and details

## Place in the sequence

- **Blocked by:** T12 — Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor · **Blocks:** T14 — Stream a session's moves over SSE with Last-Event-ID replay, T16 — Build SCR-01 on the game page: strategy pickers and Start (create, then start) · **Wave:** 7 (after T12).
- **Lane:** shares `session-service/src/main/java/com/tictactoe/session/adapters/in/web/ProblemDetailsAdvice.java` with T14 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** to choose a strategy for each player and press Start
> **So that** a new session plays a whole game on its own, without any input from me
>
> — `spec.md §4, US-01, verbatim` · full text: [spec.md](../spec.md)

> **As a** hiring reviewer
> **I want** to fetch a session's details (strategies, simulation state, move history) and the engine's own view of its game
> **So that** I can check that both services agree without using the page
>
> — `spec.md §4, US-07, verbatim` · full text: [spec.md](../spec.md)

The session's HTTP face: Start as create + start, the reviewer's session details, and the refusals the page shows.

## Inlined context

> **Session** errors are unknown strategy (the response lists the offered strategies, AC-02), running-session limit reached (AC-03), already started (AC-18) and unknown session. The response to every unknown, made-up or retention-expired session id is **identical** for details, stream and start, with no id echoed and no request-specific `instance` (AC-16).
>
> — `sad.md §8, Error handling (session), abridged` · full text: [sad.md](../sad.md)

> The session API **has no operation that places a move**, and the page has no such control (AC-17).
>
> — `sad.md §8, Authentication / authorisation, abridged` · full text: [sad.md](../sad.md)

> | Start responsiveness p95 (session created, not waiting for the game) | ≤ 300 ms | timing assertion in the session-service slice test |
>
> — `spec.md §6, Start responsiveness, verbatim` · full text: [spec.md](../spec.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

Session base `http://localhost:8080`, no auth.

- `GET /api/v1/strategies` → `200 {strategies: [random, rule-based]}`.
- `POST /api/v1/sessions` body `{strategyX, strategyO}` (free strings, `additionalProperties: false`) → `201` `SessionDetails` + `Location` · `400 session.invalid_request` · `422 session.unknown_strategy` (+ `availableStrategies`) · `422 session.limit_reached`.
- `GET /api/v1/sessions/{sessionId}` → `200` `SessionDetails` · `404 session.not_found`.
- `POST /api/v1/sessions/{sessionId}/start` (no body) → `202` `SessionDetails` (state RUNNING) · `404` · `409 session.already_started` "A session plays its game only once."
- `SessionDetails {id, strategyX, strategyO, state, gameId|null, board[9], gameStatus, winner, winningLine, moves[{seq, player, cell, confirmedAt}], error|null}`; `error = {kind, message, rule|null}`.
- 404 body, byte-identical everywhere: `{type: urn:tictactoe:problem:session-not-found, title: Session not found, status: 404, detail: "This session does not exist or is no longer available.", code: session.not_found}`, no `instance`.
- 422 details: unknown strategy "That strategy is not offered. Available strategies: random, rule-based."; limit "Too many games are running. Try again shortly."

— `contracts/openapi.yaml, operationIds listStrategies/createSession/getSession/startSimulation + SessionNotFound, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-01 (US-01) — happy path

> **Given** a demo viewer on the game page has chosen the rule-based strategy for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** the system creates a new session with those strategies and starts its simulation straight away (creating a session and starting its simulation are two distinct steps; Start performs both), the page starts following that session without waiting for the game to finish, and, at the default pace, the first confirmed move appears within 2 seconds
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

### AC-02 (US-01) — error

> **Given** a demo viewer asks to start a session with a strategy that is not one of the offered strategies
> **When** the demo viewer presses Start
> **Then** the system creates no session and tells the demo viewer which strategies are available
>
> — `spec.md §5, AC-02, verbatim` · full text: [spec.md](../spec.md)

### AC-03 (US-01) — domain invariant: running-session limit

> **Given** the number of running sessions has reached the running-session limit
> **When** a demo viewer presses Start
> **Then** the system creates no session and tells the demo viewer that too many games are running and to try again shortly
>
> — `spec.md §5, AC-03, verbatim` · full text: [spec.md](../spec.md)

### AC-15 (US-07) — happy path

> **Given** a session exists
> **When** a hiring reviewer asks for that session's details and, separately, for the engine's view of its game
> **Then** the reviewer sees the session's strategies, simulation state, the identifier of its game in the engine, board, game status and full move history in order, and the engine's view shows the same board and game status (for an errored session the engine may be at most one unconfirmed move ahead — §6 Integrity)
>
> — `spec.md §5, AC-15, verbatim` · full text: [spec.md](../spec.md)

### AC-16 (US-09) — authorization

> **Given** a hiring reviewer or demo viewer does not know a session's identifier
> **When** they address a session in any way — asking for its details, following it live, or starting its simulation — using an unknown or mistyped identifier
> **Then** the response for an unknown, made-up, or retention-expired identifier is identical, reveals neither whether such a session ever existed nor any other session's data, and the system offers no way to list sessions
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

### AC-17 (US-09) — authorization

> **Given** a session is running
> **When** anyone other than that session's automated players tries, through the game page or the session, to place a move in that session
> **Then** the system refuses, the board and move log are unchanged, and the game page offers no control for placing a move
>
> — `spec.md §5, AC-17, verbatim` · full text: [spec.md](../spec.md)

### AC-18 (US-07) — domain invariant: a session plays its game once

> **Given** a session whose simulation state is running, finished or errored (only a created session can be started)
> **When** a simulation of that session is requested again
> **Then** the system refuses, explaining that a session plays its game only once, and the existing game is untouched
>
> — `spec.md §5, AC-18, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] DTO records + mapping from `Session` — `session-service/src/main/java/com/tictactoe/session/adapters/in/web/dto/`
- [ ] `SessionController` for the four operations; `sessionId` in MDC — `session-service/src/main/java/com/tictactoe/session/adapters/in/web/SessionController.java`
- [ ] One `@RestControllerAdvice` for the service (unknown strategy, limit, already started, not found, malformed body, non-UUID path id) — `session-service/src/main/java/com/tictactoe/session/adapters/in/web/ProblemDetailsAdvice.java`
- [ ] `SessionControllerTest` (`@SpringBootTest(RANDOM_PORT)`, WireMock engine), incl. the Start timing assertion and "no move endpoint" — `session-service/src/test/java/com/tictactoe/session/adapters/in/web/`

## Edge cases

| Case | Behaviour |
|---|---|
| Path id `not-a-uuid` | The same 404 body as an unknown UUID — never a framework 400 (AC-16 "mistyped") |
| `strategyX: ""` | 422 `session.unknown_strategy` (a string outside the catalog) |
| Missing `strategyO`, non-JSON body, extra field | 400 `session.invalid_request` |
| `POST /api/v1/sessions/{id}/moves` or any move-placing verb | No such route (404/405 from routing); asserted in the test (AC-17) |
| Start while the engine is down | 202 at once (the game is created in the background, AC-07c) |

## Definition of Done

- [ ] A session slice test against a WireMock engine returns the contracted status, Problem code and body for every listStrategies/createSession/startSimulation/getSession branch, the 404 body is byte-identical for unknown, made-up and non-UUID ids, no endpoint places a move, and Start p95 ≤ 300 ms.
- [ ] `SessionControllerTest` passes for every branch above
- [ ] Start p95 ≤ 300 ms asserted over ≥ 20 calls
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
