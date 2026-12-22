---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
ticket: "auto-play-game"
---

# 0003 — Replay the original confirmation for an identical move retry

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

The session submits each move to the engine as `(gameId, seq, player, cell)` and retries after a timeout. If the engine applied the move but the confirmation was lost, the retry arrives as a duplicate `seq`. The project convention (CLAUDE.md, `architecture-map.md`) said "409 for a duplicate or out-of-order `seq`". AC-13 instead requires the retry to receive **the original confirmation**. Spec §8 OQ-3 asked for this to be settled in an ADR before design finished.

## Decision drivers

- §1 quality goal 1 (integrity): 0 duplicate marks and 0 divergence, including retry-after-timeout and concurrent submissions (spec §6 Integrity).
- AC-11, AC-13, AC-14, AC-14b define the exact outcomes for replays, conflicts, gaps and "game over".
- US-05: the engine is the only judge. The session must not have to infer whether a move landed.

## Considered options

1. **Replay the original confirmation.** The engine keeps each game's ordered list of applied moves. An identical retry of an applied `seq` returns the same success response the original got. A conflicting or out-of-order `seq` gets 409.
2. **409 for every duplicate, and the session reconciles.** The engine rejects any already-used `seq`. On 409 the session reads the game state and decides itself whether the move was its own.
3. **Idempotency-Key header with a stored response cache.** The session sends a unique key per attempt group, and the engine caches the response per key.

## Decision outcome

**Chosen:** option 1. A submission is evaluated inside one atomic `compute` on the game, in this order:

1. `seq ≤ N` and a player other than the one who made move `seq` → **422**, rule "out of turn", whatever the cell (AC-14: a move naming the other player is refused as out of turn). *(Added 2026-12-22 after review: the implementation always checked this first; this list had left it out.)*
2. `seq ≤ N` and the same player and cell as the move applied under `seq` → **success**, with the original confirmation: the board and game status right after move `seq`, rebuilt from moves 1..`seq`.
3. `seq ≤ N` with a different cell → **409**, rule "each move number is accepted once and in order".
4. The game is won or drawn and `seq > N` → **422**, rule "the game is already over" (AC-11).
5. `seq > N + 1` → **409**, rule "each move number is accepted once and in order".
6. `seq = N + 1`: a player that does not match the parity (odd = X, even = O), an occupied cell or an off-board cell → **422**, naming the broken rule (AC-10, AC-14).
7. Otherwise → apply the move, decide the status (in progress / won with winner and winning line / draw), return the confirmation.

Unknown game → **404**. Because all of this happens in one `compute` per game, two simultaneous submissions of `N + 1` serialize: the identical one gets the same confirmation, and a different one is refused (AC-14b). Option 2 moves the "did my move land" judgment into the session and adds a round trip that can itself time out. Option 3 duplicates what `(gameId, seq)` already identifies uniquely.

## Consequences

**Positive**
- A retry is safe by construction. ADR-0005 can retry a submit without any extra reconciliation.
- AC-11, AC-13, AC-14 and AC-14b map one-to-one onto the six ordered checks, which unit tests can cover without Spring.

**Negative**
- The engine stores move history, not just the board (at most 9 moves per game, so the cost is trivial).
- The check order is load-bearing. Checking "game over" before "replay" would wrongly refuse the retry of the winning move.

**Neutral**
- The project convention is amended in the same change: CLAUDE.md and `architecture-map.md` now read "an identical retry of an applied `seq` returns its original confirmation. 409 for a different cell under an applied `seq` or a gap. 422 for an illegal move or a move after game over. 404 for an unknown game."

## Links

- Spec: [[../spec.md]] AC-10, AC-11, AC-13, AC-14, AC-14b, §8 OQ-3
- SAD: [[../sad.md]] §4, §8
- Related ADR: [[0005-retry-engine-calls-within-a-5s-per-move-deadline]]
