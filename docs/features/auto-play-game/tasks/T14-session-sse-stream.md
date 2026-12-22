---
id: T14
title: "Stream a session's moves over SSE with Last-Event-ID replay"
layer: "ports"
deps: ["T13"]
blocks: ["T17", "T19", "T20"]
acs: ["AC-06", "AC-16"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/adapters/in/web/SessionStreamController.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/SseFeedSubscriber.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/ProblemDetailsAdvice.java", "session-service/src/test/java/com/tictactoe/session/adapters/in/web/SessionStreamControllerTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 52 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T14 — Stream a session's moves over SSE with Last-Event-ID replay

## Place in the sequence

- **Blocked by:** T13 — Serve the session REST API: strategies, create, start and details · **Blocks:** T17 — Build SCR-02 live view: replay, live moves, result and reconnect, T19 — Pin engine-failure, retry and concurrency behaviour in session slice tests against WireMock, T20 — Prove a full automated game across both real services in the system test · **Wave:** 8 (after T13).
- **Lane:** shares `session-service/src/main/java/com/tictactoe/session/adapters/in/web/ProblemDetailsAdvice.java` with T13 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** a reload or dropped connection to show me every confirmed move so far and then keep updating
> **So that** my board never disagrees with the real game
>
> — `spec.md §4, US-03, verbatim` · full text: [spec.md](../spec.md)

The live wire the page and the system test read: replay first, then live, terminal events that close the stream.

## Inlined context

> 1. **Subscribe:** replay `move` events for the confirmed moves after `Last-Event-ID`, in order.
> 2. **Session running:** live `move` events follow. A **heartbeat comment** (`: keep-alive`) is sent every 15 s
>    while idle (SAD §8).
> 3. **Session finished / errored:** the server sends the terminal event and completes the response. A
>    terminal event completes **every** emitter of that session.
> 4. **The client must call `eventSource.close()` on `finished` or `errored`.** `EventSource` otherwise
>    reconnects automatically after the server closes. The reconnect would be harmless, because it gets the
>    replay and the terminal event again, but it would loop.
> 5. A failed send to one client drops only that emitter (SAD §8).
>
> — `contracts/events.md §Stream lifecycle, verbatim` · full text: [events.md](../contracts/events.md)

> - **Unknown session:** refused with `404 session.not_found` (`application/problem+json`) **before** the
>   stream opens. The body is identical to every other unknown-session response (AC-16). `EventSource` reports
>   this as `onerror` with `readyState = CLOSED`, and the page shows SCR-03.
>
> — `contracts/events.md §Channel, unknown session, verbatim` · full text: [events.md](../contracts/events.md)

> the event `id` is `seq`, and every subscription replays (ADR-0006). A heartbeat comment every 15 s keeps idle connections open.
>
> — `sad.md §8, Server push (SSE), abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

- `GET /api/v1/sessions/{sessionId}/events` (`streamSessionEvents`), optional header `Last-Event-ID` (integer 0..9; absent → replay from move 1) → `200 text/event-stream` · `404 session.not_found` (`application/problem+json`, identical body, before the stream opens).
- `event: move`, `id: <seq>`, data `MoveEvent {seq, player, cell {row, col}, gameStatus, confirmedAt}`.
- `event: finished`, **no id**, data `FinishedEvent {gameStatus WON|DRAW, winner|null, winningLine|null}`.
- `event: errored`, **no id**, data `ErroredEvent {kind, message, rule|null}`.
- Heartbeat comment `: keep-alive` every 15 s while idle.

— `contracts/openapi.yaml, operationId streamSessionEvents + MoveEvent/FinishedEvent/ErroredEvent, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml), [events.md](../contracts/events.md)

## Acceptance criteria

### AC-06 (US-03) — happy path

> **Given** a session has confirmed moves 1 to N and a demo viewer reloads the page or reconnects
> **When** the page reconnects to that session
> **Then** the board and the move log show confirmed moves 1 to N in order with no gaps or duplicates and then continue live; if the session has already finished, the demo viewer sees the final board and result and no further updates arrive; if the session has errored, the demo viewer sees the last confirmed board and the same plain-language error reason, and no further updates arrive. A reload keeps following the same session, and the session's page link opens the same session in another tab
>
> — `spec.md §5, AC-06, verbatim` · full text: [spec.md](../spec.md)

### AC-16 (US-09) — authorization

> **Given** a hiring reviewer or demo viewer does not know a session's identifier
> **When** they address a session in any way — asking for its details, following it live, or starting its simulation — using an unknown or mistyped identifier
> **Then** the response for an unknown, made-up, or retention-expired identifier is identical, reveals neither whether such a session ever existed nor any other session's data, and the system offers no way to list sessions
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `SseFeedSubscriber` adapts an `SseEmitter` to `FeedSubscriber` (JSON data, `id` only on `move`) — `session-service/src/main/java/com/tictactoe/session/adapters/in/web/SseFeedSubscriber.java`
- [ ] `SessionStreamController`: look the session up first (unknown → the shared 404 via the advice), parse `Last-Event-ID`, subscribe through `SessionFeed` — `session-service/src/main/java/com/tictactoe/session/adapters/in/web/SessionStreamController.java`
- [ ] Heartbeat every `simulation.heartbeat` (15 s) on a scheduler; a failed send unregisters that emitter
- [ ] `SessionStreamControllerTest` (WireMock engine; read the raw stream) — `session-service/src/test/java/com/tictactoe/session/adapters/in/web/`

## Edge cases

| Case | Behaviour |
|---|---|
| `Last-Event-ID: 3` on a running session at N = 5 | Moves 4, 5, then live |
| Subscribe to a finished session | All moves, `finished`, stream completes |
| Subscribe to an errored session | Moves so far, `errored` with the same reason, stream completes (AC-06) |
| `Last-Event-ID: abc` | Not pinned; treat as absent (replay all — the page dedupes) and note it in the test |
| Unknown / expired / non-UUID id | Same 404 body as T13, no stream opened (AC-16) |

## Definition of Done

- [ ] A session slice test reconnecting with and without Last-Event-ID to running, finished and errored sessions receives moves 1..N without gaps or duplicates followed by live moves or the same terminal event, and an unknown session gets the identical 404 before any stream opens.
- [ ] `SessionStreamControllerTest` passes for running / finished / errored reconnects and the 404
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
