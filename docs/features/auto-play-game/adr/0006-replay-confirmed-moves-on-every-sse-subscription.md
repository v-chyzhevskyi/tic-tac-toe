---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
ticket: "auto-play-game"
---

# 0006 — Replay confirmed moves on every SSE subscription

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

The page follows a session over SSE (`SseEmitter` on the server, `EventSource` in the browser, per the repo convention). After a reload, a dropped connection or a link opened in another tab, the page must show confirmed moves 1..N with no gaps or duplicates and then continue live. A finished or errored session must show its final board and its result or reason, with no further updates (AC-06). The hard case is a race: a move confirmed at the same moment a viewer subscribes.

## Decision drivers

- §1 quality goal 3: live delay p95 ≤ 500 ms, and catch-up with no gaps or duplicates (spec §6, AC-06).
- AC-12: the page shows only confirmed moves, and the game status shown is the engine's.
- `EventSource` reconnects on its own and sends `Last-Event-ID`, the `id` of the last event it received.

## Considered options

1. **Replay on every subscription, under a per-session lock.** The stream request alone brings the page up to date.
2. **A snapshot read first, then a live-only stream.** The page reads session details, draws moves 1..N, then subscribes to a stream that carries only new events, dropping duplicates by `seq`.

## Decision outcome

**Chosen:** option 1. Each session has an event hub in `session-service`:

- **Events:** `move` (SSE `id` = `seq`. Data: `seq`, player, cell, the engine's game status after the move, the confirmation time), `finished` (the result, plus the winner and winning line on a win), `errored` (a plain-language reason).
- **Subscribe:** while holding the session's lock, take the confirmed moves after `Last-Event-ID` (all of them when the header is absent, as on a page load), register the emitter, and send those moves. If the session has already finished or errored, send its terminal event and complete the stream.
- **Publish:** while holding the same lock, append the confirmed move to the session and send it to every registered emitter. On a terminal event, complete and drop all emitters.
- **Unknown session:** the stream request is refused before any stream opens, with the same response as every other unknown-session request (AC-16).

Because subscribing and publishing both hold the same lock, a move is either in the snapshot or in the live feed, never both and never neither. The page also ignores a `move` whose `seq` it has already drawn, as a second line of defence. Option 2 leaves a window between the snapshot read and the subscription in which a move can slip by. Closing it would need retry-on-gap logic in the page, and an automatic `EventSource` reconnect would still not recover the moves missed meanwhile.

## Consequences

**Positive**
- One mechanism covers a page load, an automatic reconnect and a second tab. The page never needs a separate catch-up read.
- The stream is self-describing, so the system test can measure live delay from `move` events alone.

**Negative**
- Sends to emitters happen while the lock is held. A slow client delays publishing for that session only, and the cost is bounded by at most 9 small events per game.
- Each long-lived stream holds a connection. A heartbeat comment keeps idle proxies from dropping it (§8).

**Neutral**
- The SSE event names and payload fields are a contract between the page and `session-service`, documented at the `api` stage.

## Links

- Spec: [[../spec.md]] AC-05, AC-06, AC-12, AC-16, §6 Live delay
- UX flows: [[../ux-flows.md]] Flow US-02, Flow US-03
- SAD: [[../sad.md]] §4, §6
- Related ADR: [[0002-render-the-game-page-client-side-from-sse-events]], [[0004-run-each-simulation-on-its-own-virtual-thread]]
