---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: M
---

# Events — auto-play-game

This is the async contract for the one push channel in this feature: the **server-sent event stream** from
`session-service` to the game page (ADR-0002, ADR-0006). It is derived from `sad.md` §6 Critical flows 1–3,
Flow 5 and Flow 7. Every event here is a message from session to page in one of those diagrams.

There is **no message bus and no service-to-service event** (SAD §8 "Events (between services)"). The engine
never calls the session. All session → engine integration is synchronous HTTP (`openapi.yaml`, tag `engine`).

## Channel: `GET /api/v1/sessions/{sessionId}/events`

- **Producer:** `session-service`. `SessionFeed` (per-session subscriber registry + lock) is fed by
  `SimulationRunner` and exposed through `SessionStreamController` (`SseEmitter`).
- **Consumers:** the game page (`static/index.html`, browser `EventSource`), the system test (live-delay
  measurement, QG-3), and the session slice tests (reconnect with `Last-Event-ID`).
- **Delivery:** at-least-once to a connected client, with gap-free catch-up. Every subscription replays the
  confirmed moves after `Last-Event-ID` (all of them when the header is absent) under the same per-session
  lock that publishing holds. A move is therefore either in the replay or in the live feed, never both and
  never neither (ADR-0006).
- **Ordering:** strictly by `seq` within one session. Moves of different sessions never share a stream (AC-04).
- **Content type:** `text/event-stream`. Every `data:` line is one JSON object (schemas in `openapi.yaml`
  `components.schemas`).
- **Unknown session:** refused with `404 session.not_found` (`application/problem+json`) **before** the
  stream opens. The body is identical to every other unknown-session response (AC-16). `EventSource` reports
  this as `onerror` with `readyState = CLOSED`, and the page shows SCR-03.

## Event: `move`

One per confirmed move, sent only after the engine has confirmed it (AC-12).

```
id: 3
event: move
data: {"seq":3,"player":"X","cell":{"row":0,"col":1},"gameStatus":"IN_PROGRESS","confirmedAt":"2026-01-01T00:00:03Z"}
```

- **SSE `id`:** `seq`. The browser echoes it as `Last-Event-ID` on reconnect.
- **Payload:** `MoveEvent`, with required `seq` (1..9), `player` (`X`|`O`), `cell` (`{row, col}`, 0..2),
  `gameStatus` (the engine's status right after this move), and `confirmedAt` (ISO-8601, when the session
  received the confirmation; the live-delay probe, spec §6).
- **Origin:** Critical flow 1 → "move event (seq, player, cell, game status)". Critical flow 3 → "move events
  for the missing confirmed moves". Flow 7 → "publish move K".
- **Client rule:** ignore a `move` whose `seq` is already drawn. This is a second line of defence (ADR-0006).

## Event: `finished`

Terminal. Sent once the engine declares a win or a draw. It is also sent on subscription to an already-finished session.

```
event: finished
data: {"gameStatus":"WON","winner":"X","winningLine":[{"row":0,"col":0},{"row":0,"col":1},{"row":0,"col":2}]}
```

- **SSE `id`:** none, so the client's `Last-Event-ID` stays the last move's `seq`.
- **Payload:** `FinishedEvent`, with required `gameStatus` (`WON`|`DRAW`), `winner` (`X`|`O`, null on a
  draw), and `winningLine` (3 cells, null on a draw).
- **Origin:** Critical flow 1 → "finished event". Critical flow 3 → "finished event, then the stream closes".

## Event: `errored`

Terminal. Sent when the session ends as errored. It is also sent, with the same reason, on subscription to an
already-errored session (AC-06).

```
event: errored
data: {"kind":"RULE_REFUSED","message":"That cell is already taken.","rule":"urn:tictactoe:problem:cell-occupied"}
```

- **SSE `id`:** none.
- **Payload:** `ErroredEvent` (= `SessionError`), with required `kind`, `message` and `rule`.

  | `kind` | Cause | `message` | `rule` |
  |---|---|---|---|
  | `ENGINE_UNAVAILABLE` | retry budget spent: no connection, timeout, or 5xx (AC-07, AC-07c); or, at once and without retry, the engine rejected the session's request itself: any other 4xx (a malformed move, or any 4xx to create a game) | "The game engine is unavailable." | null |
  | `GAME_LOST` | engine answered 404 `game.not_found` (AC-09) | "The game engine lost this game." | null |
  | `RULE_REFUSED` | engine answered 409 / 422 to a move (AC-07b); an unreadable Problem body gives "The game engine refused the move." and `about:blank` | the engine Problem's `detail` | the engine Problem's `type` |
- **Origin:** Critical flow 2 → the three `errored` branches. Flow 5 → "errored event (the game engine is
  unavailable)". Critical flow 3 → "errored event with the same reason, then the stream closes".

## Stream lifecycle

1. **Subscribe:** replay `move` events for the confirmed moves after `Last-Event-ID`, in order.
2. **Session running:** live `move` events follow. A **heartbeat comment** (`: keep-alive`) is sent every 15 s
   while idle (SAD §8).
3. **Session finished / errored:** the server sends the terminal event and completes the response. A
   terminal event completes **every** emitter of that session.
4. **The client must call `eventSource.close()` on `finished` or `errored`.** `EventSource` otherwise
   reconnects automatically after the server closes. The reconnect would be harmless, because it gets the
   replay and the terminal event again, but it would loop.
5. A failed send to one client drops only that emitter (SAD §8).

## Idempotency & retry

- **Idempotency:** consumers dedupe `move` by `seq` (= SSE `id`). Terminal events carry no id. A repeated
  terminal event after a reconnect is identical and idempotent for the page.
- **Retry:** client-driven. `EventSource` reconnects with `Last-Event-ID`, and the server replays from there.
  There is no server-side redelivery queue.
- **Dead-letter:** N/A. A dropped client loses nothing, because every subscription replays from the session's
  confirmed-move log until retention removes the session (20 min after it ends, ADR-0007). After that the
  stream answers `404 session.not_found`.

## Schema registry

- Registry: `docs/features/auto-play-game/contracts/openapi.yaml`, `components.schemas` (`MoveEvent`,
  `FinishedEvent`, `ErroredEvent`). This is the single source for the payload shapes.
- Validator: none wired yet (the repo has no OpenAPI tooling). The session slice tests and the system test
  pin the payloads by parsing the stream.
- **Backwards-compat policy:** additive only. A new optional field is fine. Removing or renaming a field, or a
  new event name the page must handle, bumps `info.version` with a CHANGELOG line.
