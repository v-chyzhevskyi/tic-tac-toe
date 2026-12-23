---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
ticket: "llm-players"
---

# 0006 — Carry the move origin on every confirmed move and derive the thinking state on the page

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

The page must show every move's origin, attempts and thinking time, live and after a reload (AC-04, AC-12). It must also show a model player as thinking within 500 ms of Start or of the previous confirmed move (AC-17, spec §6 First sign of life). `ux-flows.md` left to design how the thinking state reaches the page and how the origin is carried. Today the stream sends `move` (event id = `seq`), `finished` and `errored`, and replays the confirmed moves to every new subscriber (auto-play-game ADR-0006).

## Decision drivers

- AC-12: no move ever lacks its origin, and a retried confirmation shows its origin once.
- AC-17: thinking from the moment the model is asked, which is right after the previous confirmed move or right after Start.
- Keep the replay-then-live guarantee of auto-play-game ADR-0006 intact.

## Considered options

1. **Origin on every confirmed move; thinking derived on the page.** The page knows each player's strategy from the create response or the session details. It shows "<player> is thinking" whenever the session is running and the player to move uses the model strategy.
2. **Origin on every confirmed move; a new `thinking` SSE event** sent when the model strategy starts a move, and re-sent after replay to a subscriber that joins mid-thought.

## Decision outcome

**Chosen:** option 1.
- The origin becomes part of `ConfirmedMove` and is recorded in the same atomic update as the move.
- An identical retry of the same `seq` finds the move already recorded and adds nothing.
- The `move` event and the session details' move list carry it, so the existing replay delivers it after any reload (AC-12).
- The thinking state needs no network step at all. The server asks the model exactly when the page starts showing it, so the two agree without a new event type or a new replay rule.

## Consequences

**Positive**
- No new `FeedEvent` variant, no event without an id, no change to `SessionFeed` locking.
- The thinking state survives a reload: it is recomputed from the replayed moves.

**Negative**
- "Thinking" also covers the remainder of the pace and any engine retries after the model has answered: the page reads it as "waiting for this player". Only the server-side timing (the model is asked right after the previous confirmed move) is tested in a slice test, against the stub's request time.

**Neutral**
- The strategies response also tells the page whether the model strategy is available, why not, and the offered language models in order with the default (AC-13, AC-19). The `api` stage fixes the shape.

## Links

- Spec: [[../spec.md]] AC-04, AC-12, AC-13, AC-17, AC-19, §6 First sign of life
- SAD: [[../sad.md]] §4, §5, §8
- Related ADR: [[0001-extend-the-session-service-and-the-game-page-and-leave-the-engine-unchanged]], [[0002-widen-the-strategy-port-to-return-a-proposed-move-with-its-origin]], auto-play-game [[../../auto-play-game/adr/0006-replay-confirmed-moves-on-every-sse-subscription]]
