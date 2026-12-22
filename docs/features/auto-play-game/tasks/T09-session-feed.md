---
id: T09
title: "Build the SessionFeed: replay-then-live fan-out under a per-session lock"
layer: "app"
deps: ["T04"]
blocks: ["T10"]
acs: ["AC-04", "AC-06"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/app/SessionFeed.java", "session-service/src/main/java/com/tictactoe/session/app/FeedSubscriber.java", "session-service/src/main/java/com/tictactoe/session/app/FeedEvent.java", "session-service/src/test/java/com/tictactoe/session/app/SessionFeedTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 41 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T09 — Build the SessionFeed: replay-then-live fan-out under a per-session lock

## Place in the sequence

- **Blocked by:** T04 — Model the Session aggregate and its simulation-state machine · **Blocks:** T10 — Run each session's game on a virtual thread: create, choose, submit, record, pace · **Wave:** 2 (after T04).
- **Lane:** own lane.

## Why (user story)

> **As a** demo viewer
> **I want** a reload or dropped connection to show me every confirmed move so far and then keep updating
> **So that** my board never disagrees with the real game
>
> — `spec.md §4, US-03, verbatim` · full text: [spec.md](../spec.md)

The gap-free, duplicate-free hand-over between "moves so far" and "live moves" that makes a reload or reconnect trustworthy.

## Inlined context

> - **Subscribe:** while holding the session's lock, take the confirmed moves after `Last-Event-ID` (all of them when the header is absent, as on a page load), register the emitter, and send those moves. If the session has already finished or errored, send its terminal event and complete the stream.
> - **Publish:** while holding the same lock, append the confirmed move to the session and send it to every registered emitter. On a terminal event, complete and drop all emitters.
>
> — `adr/0006-replay-confirmed-moves-on-every-sse-subscription.md Decision outcome, verbatim` · full text: [0006-replay-confirmed-moves-on-every-sse-subscription.md](../adr/0006-replay-confirmed-moves-on-every-sse-subscription.md)

> Because subscribing and publishing both hold the same lock, a move is either in the snapshot or in the live feed, never both and never neither. The page also ignores a `move` whose `seq` it has already drawn, as a second line of defence. Option 2 leaves a window between the snapshot read and the subscription in which a move can slip by. Closing it would need retry-on-gap logic in the page, and an automatic `EventSource` reconnect would still not recover the moves missed meanwhile.
>
> — `adr/0006-replay-confirmed-moves-on-every-sse-subscription.md Decision outcome, why one lock, verbatim` · full text: [0006-replay-confirmed-moves-on-every-sse-subscription.md](../adr/0006-replay-confirmed-moves-on-every-sse-subscription.md)

> A failed send drops that emitter only. A terminal event completes every emitter of the session.
>
> — `sad.md §8, Server push (SSE), abridged` · full text: [sad.md](../sad.md)

> the `SessionFeed` subscriber registry and per-session lock (ADR-0006) [are] runtime state … gone when the session ends.
>
> — `data-model.md §Session, not part of the stored model, abridged` · full text: [data-model.md](../data-model.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface (T14 wraps an `SseEmitter` as a `FeedSubscriber` and puts these events on the wire).

## Acceptance criteria

### AC-04 (US-01) — domain invariant: sessions are independent

> **Given** session A is still running for a demo viewer
> **When** the demo viewer presses Start again
> **Then** an independent session B starts and the page follows it, session A plays its game to the end on its own, and no move of one session ever appears in the other
>
> — `spec.md §5, AC-04, verbatim` · full text: [spec.md](../spec.md)

### AC-06 (US-03) — happy path

> **Given** a session has confirmed moves 1 to N and a demo viewer reloads the page or reconnects
> **When** the page reconnects to that session
> **Then** the board and the move log show confirmed moves 1 to N in order with no gaps or duplicates and then continue live; if the session has already finished, the demo viewer sees the final board and result and no further updates arrive; if the session has errored, the demo viewer sees the last confirmed board and the same plain-language error reason, and no further updates arrive. A reload keeps following the same session, and the session's page link opens the same session in another tab
>
> — `spec.md §5, AC-06, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `FeedSubscriber` port (send move / finished / errored, complete) and `FeedEvent` types — `session-service/src/main/java/com/tictactoe/session/app/`
- [ ] `SessionFeed` with a lock per session id. It does **not** read the repository itself: publish takes the append action and subscribe takes the snapshot read, each run under that session's lock, so the feed stays independent of T08 — `session-service/src/main/java/com/tictactoe/session/app/SessionFeed.java`
- [ ] Subscribe: replay moves after `lastSeenSeq`, then register, or send the terminal event and complete if the session has ended
- [ ] Publish move: append + fan-out under the lock; publish terminal: fan-out, complete and drop every subscriber, free the session's registry entry
- [ ] `SessionFeedTest` with many interleavings (threads + latch) — `session-service/src/test/java/com/tictactoe/session/app/SessionFeedTest.java`

## Edge cases

| Case | Behaviour |
|---|---|
| Subscriber joins while a move is being published | The move is in the replay **or** the live feed, never both, never neither |
| `lastSeenSeq = N` (up to date) | Nothing replayed; live continues |
| `lastSeenSeq` above N | Not pinned upstream; replay nothing (the page dedupes by `seq`) — confirm with ADR-0006 |
| Subscribe to a finished/errored session | Replay, terminal event, complete; not registered (AC-06) |
| One subscriber's send throws | Only that subscriber is dropped |
| Sessions A and B publish concurrently | Separate locks; no cross-delivery (AC-04) |

## Definition of Done

- [ ] A SessionFeed unit test publishing moves while subscribers join at random points shows every subscriber sees moves 1..N exactly once, in order, then the terminal event, and no event of one session reaches another session's subscribers.
- [ ] `SessionFeedTest` passes (randomized interleavings, terminal handling, failing subscriber, two sessions)
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
