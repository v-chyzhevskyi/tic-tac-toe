---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
ticket: "llm-players"
---

# 0002 — Widen the Strategy port to return a proposed move with its origin

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

Today the port is `Cell choose(Board board, Player me)`: synchronous, with no way to report a failure, and with nothing about where the cell came from. The simulation loop calls it once per move on the session's virtual thread. The model strategy needs three things the port does not give: to return the move origin (model or fallback, attempts, thinking time, fallback reason), to report a permanent or unexpected provider failure so that the session ends as errored (AC-09, AC-10b), and to wait up to the thinking budget. Every move must record an origin, including moves of random and rule-based (AC-04).

## Decision drivers

- Spec §1: the demo exists to show that the strategy port really extends.
- AC-04, AC-12: an origin on every confirmed move, in every session.
- AC-09, AC-10, AC-10b: provider and strategy failures end the session as errored, named as such and never as an engine failure.
- Auto-play-game ADR-0004: one virtual thread per session makes a blocking wait cheap.

## Considered options

1. **Widen the port.** `ProposedMove choose(Board board, Player me) throws InterruptedException`, where `ProposedMove` is the cell plus a `MoveOrigin`. A typed, unchecked `StrategyFailure` carries an `ErrorReason`. Every strategy goes through the same loop code.
2. **Keep the port and add a separate path.** The loop checks whether the player uses the model strategy and calls a `ModelMoveSource` instead, recording the origin itself.

## Decision outcome

**Chosen:** option 1. It is the only option that demonstrates the claim the feature is built around, and it keeps one code path for every strategy. A third unreliable strategy would plug in the same way. Option 2 leaves the old port untouched but puts a type check in the loop and two paths for one concept.

## Consequences

**Positive**
- random and rule-based return origin "strategy", so non-model sessions show the origin too (AC-04) with no special case.
- The loop maps `StrategyFailure` to errored with its reason, so "the game engine is unavailable" can no longer be reported for a strategy fault (AC-10).
- `InterruptedException` on the signature makes shutdown explicit: an interrupted wait ends the loop with no fallback and no engine call.

**Negative**
- Both existing strategies, their tests and the loop change, along with `ConfirmedMove` and the move DTOs (ADR-0006).
- The port declares a wait that only one implementation uses.

**Neutral**
- `Strategy`, `ProposedMove`, `MoveOrigin` and `StrategyFailure` stay in `domain` with no Spring imports. The model strategy itself lives in `app`, because it uses the `LanguageModel` port (§5).

## Links

- Spec: [[../spec.md]] §1, AC-04, AC-09, AC-10, AC-10b, AC-12
- SAD: [[../sad.md]] §4, §5
- Related ADR: [[0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it]], [[0006-carry-the-move-origin-on-every-confirmed-move-and-derive-the-thinking-state-on-the-page]]
