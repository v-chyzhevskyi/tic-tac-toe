---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
ticket: "auto-play-game"
---

# 0005 — Retry engine calls within a 5 s per-move deadline

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

The session calls the engine to create a game and to submit each move. The spec defines the retry budget in time, not in attempts: 5 s per move, reset after each confirmed move. It spells out what spends the budget (no connection, no answer within the call timeout, an internal engine failure) and what must never be retried (a rule refusal). The backoff curve is left to design.

## Decision drivers

- Spec §6 Retry tolerance: an outage of ≤ 5 s per move lets the game continue. A longer one ends the session as errored ≤ 10 s after the first failed attempt.
- AC-07, AC-07b, AC-07c, AC-08, AC-09: which failures are retried, and the plain-language reason for each kind of end.
- §6.1 abuse case "retry storm": retries are bounded with backoff and capped by the running-session limit.
- ADR-0003: an identical move retry is safe, because the engine replays the original confirmation.

## Considered options

1. **A small hand-written deadline budget in the session's app layer**, with an injected `Clock`.
2. **A retry library**, either Spring Framework 7's built-in retry support or Resilience4j, configured with exponential backoff and a retry predicate.

## Decision outcome

**Chosen:** option 1. For each engine call:

- **Timeouts:** connect 500 ms, read 1 s (set on the `RestClient`).
- **Retried:** connection failure, a read timeout, any 5xx. **Not retried:** 409 / 422, which end the session as errored at once and name the broken rule from the engine's Problem Detail, and 404, which ends it with "the game engine lost this game" (AC-09). Any other 4xx (a malformed move request, or any 4xx to create a game) is not retried either: it ends the session at once as "the game engine is unavailable" (`ENGINE_UNAVAILABLE`), because the engine rejected the session's own request and repeating it cannot help. *(Added 2026-12-22 after re-review R-02; the code has done this since T26.)*
- **Budget:** the deadline is the start of the first failed attempt + 5 s. Backoff starts at 100 ms, doubles, is capped at 1 s, and uses full jitter (a random wait between 0 and the current step, so 100 sessions do not retry in lockstep). If the next backoff wait would pass the deadline, it is shortened so that **a final attempt always starts exactly at the deadline**, and no attempt starts after it. An attempt that could still be running at the deadline (one that would start less than connect + read timeout = 1.5 s before it) is not made; the budget waits for the deadline instead, so a slow failure (an engine that stops answering) cannot skip the final attempt. *(Made explicit 2026-12-22 after review F-01, which found that case missing in the code.)* An outage of ≤ 5 s from the first failed attempt is therefore always absorbed. The last attempt ends by deadline + 1.5 s, and the session is errored ≤ 6.5 s after the first failed attempt, inside the 10 s limit.
- **Reset:** the budget resets after each confirmed move and applies separately to the create-game call.

All numbers live in `@ConfigurationProperties` in `session/config`. A library thinks in attempt counts, and fitting "5 s since the first failure, reset per move" onto one would mean tuning or wrapping it. The test with a controlled clock is simpler against our own small class.

## Consequences

**Positive**
- The behaviour matches the spec's wording line for line, and unit tests check it with a fake clock and no real waiting.
- No new dependency.

**Negative**
- About 60 lines of our own retry code to maintain.
- The deadline-clamped final attempt is a boundary that is easy to get wrong. A slice test pins it with an outage that ends just before the deadline, next to outages clearly inside (≈ 3 s) and outside (≈ 7 s) the budget.
- Game creation has no replay. A create call that times out after the engine created the game leaves an orphan game in the engine, which retention removes (§8, §11).

**Neutral**
- Swapping in a library later stays inside `session/app` (hours, not days).

## Links

- Spec: [[../spec.md]] AC-07, AC-07b, AC-07c, AC-08, AC-09, §6 Retry tolerance, §6.1
- SAD: [[../sad.md]] §4, §8, §10
- Related ADR: [[0003-replay-the-original-confirmation-for-an-identical-move-retry]], [[0004-run-each-simulation-on-its-own-virtual-thread]]
