---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
ticket: "llm-players"
---

# 0003 — Bound each model move by one deadline and cut the call in flight at it

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

A model move has a thinking budget of ≤ 3 attempts and ≤ 10 s from the moment it is asked, including an answer still in flight (spec §6, AC-07). A temporary provider failure, including "it does not answer in time", uses one attempt (AC-08). The provider publishes no latency figures. Spec §8 OQ-4 left open whether each attempt has its own time limit. Shutdown while a model player is thinking must never produce a fallback move or an engine call, and the service must stop within 2 s (spec §6 Shutdown).

## Decision drivers

- Spec §6 Thinking budget, Calls per game (≤ 27), Shutdown, and Game duration (≤ 100 s worst case).
- AC-07: no later answer to a move that fell back is ever used. AC-08: a slow answer is a temporary failure that uses one attempt.
- AC-17: thinking time counts against the pace.
- Tests run against a controlled clock with no real waiting (spec §6 measurement).

## Considered options

1. **One deadline plus a per-attempt limit of 5 s (default).** Each attempt waits at most min(attempt limit, time left before the deadline).
2. **One deadline only.** An attempt may use all the time left, as in the spec's default for OQ-4.

## Decision outcome

**Chosen:** option 1.
- A pure `ThinkingBudget` in `domain` holds the deadline (asked-at + thinking time), the attempts used, and the cause of the last failed attempt. It works against an injected `Clock`, like `RetryBudget`.
- `ModelStrategy` runs each provider call on a helper virtual thread and waits on it with a timeout of min(attempt limit, time left).
- On timeout it cancels the call and counts a temporary failure ("no answer in time"), so a late answer is never read.
- When attempts or time run out, it picks a uniformly random empty cell with the seedable `Random` and returns origin "fallback". The reason is "no answer in time" if the deadline passed while an answer was awaited, otherwise the cause of the last failed attempt (AC-04).
- An interrupt of the session thread cancels the call and propagates `InterruptedException`, with no fallback (spec §6 Shutdown).

A per-attempt limit is what makes AC-08's "does not answer in time" mean one attempt, and not the whole budget, so one stuck call can no longer force a fallback.

## Consequences

**Positive**
- One stuck call costs at most 5 s, leaving time for another attempt.
- The caps always hold: the attempts and the thinking time are validated at start-up (attempts 1–3, thinking time 1–10 s, attempt limit 1–10 s and ≤ thinking time).
- Tests drive time with `MutableClock` and a stub that delays its answer, with no real waiting.

**Negative**
- A healthy model that needs more than 5 s per answer always falls back. The limit is a configuration value to tune against the owner's 10-game KPI run (spec §7).
- One extra virtual thread per in-flight call, and a cancelled HTTP request whose bytes may still arrive and are discarded.

**Neutral**
- The `RestClient` read timeout is set to the attempt limit as a backstop, so a call that outlives its waiter still ends.

## Links

- Spec: [[../spec.md]] AC-04, AC-07, AC-08, AC-17, §6 Thinking budget, Shutdown, §8 OQ-4
- SAD: [[../sad.md]] §4, §8, §10
- Related ADR: [[0002-widen-the-strategy-port-to-return-a-proposed-move-with-its-origin]], [[0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected]], auto-play-game [[../../auto-play-game/adr/0005-retry-engine-calls-within-a-5s-per-move-deadline]]
