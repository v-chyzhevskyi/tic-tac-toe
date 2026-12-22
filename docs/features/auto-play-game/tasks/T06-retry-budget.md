---
id: T06
title: "Implement the 5 s per-move RetryBudget with capped, jittered backoff"
layer: "domain"
deps: []
blocks: ["T11"]
acs: ["AC-07", "AC-08"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/RetryBudget.java", "session-service/src/test/java/com/tictactoe/session/domain/RetryBudgetTest.java"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "S"   # 38 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T06 — Implement the 5 s per-move RetryBudget with capped, jittered backoff

## Place in the sequence

- **Blocked by:** nothing (starts in wave 1) · **Blocks:** T11 — End a session honestly on engine failure: bounded retry, refusals, lost game · **Wave:** 1 (no prerequisites).
- **Lane:** own lane.

## Why (user story)

> **As a** demo viewer
> **I want** a plain-language error when the game cannot continue
> **So that** I never watch a stuck board or a move made up on a player's behalf
>
> — `spec.md §4, US-04, verbatim` · full text: [spec.md](../spec.md)

The rule that decides how long a session keeps trying the engine before it honestly gives up.

## Inlined context

> - **Budget:** the deadline is the start of the first failed attempt + 5 s. Backoff starts at 100 ms, doubles, is capped at 1 s, and uses full jitter (a random wait between 0 and the current step, so 100 sessions do not retry in lockstep). If the next backoff wait would pass the deadline, it is shortened so that **a final attempt always starts exactly at the deadline**, and no attempt starts after it. An outage of ≤ 5 s from the first failed attempt is therefore always absorbed. The last attempt ends by deadline + 1.5 s, and the session is errored ≤ 6.5 s after the first failed attempt, inside the 10 s limit.
> - **Reset:** the budget resets after each confirmed move and applies separately to the create-game call.
>
> — `adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md Decision outcome, verbatim` · full text: [0005-retry-engine-calls-within-a-5s-per-move-deadline.md](../adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md)

> | Retry tolerance | retry budget = 5 s per move, reset after each confirmed move; spent by: no connection, no answer within the call timeout, an internal engine failure; engine outage ≤ 5 s per move → game continues; longer → session errored ≤ 10 s after the first failed attempt; a rule refusal by the engine is never retried (AC-07b); the backoff curve is left to design | slice tests against a stubbed engine with injected delay/outage |
>
> — `spec.md §6, Retry tolerance, verbatim` · full text: [spec.md](../spec.md)

> the `RetryBudget` (ADR-0005) [is] runtime state of a live simulation. [It is] not kept in the repository.
>
> — `data-model.md §Session, not part of the stored model, abridged` · full text: [data-model.md](../data-model.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-07 (US-04) — error

> **Given** a session is running and the engine stays unreachable beyond the per-move retry budget (§6 Retry tolerance)
> **When** the session cannot get its next move confirmed
> **Then** the session ends as errored, the demo viewer sees a plain-language reason live, the board stays at the last confirmed move, and no move is made up on a player's behalf
>
> — `spec.md §5, AC-07, verbatim` · full text: [spec.md](../spec.md)

### AC-08 (US-04) — error: transient outage

> **Given** a session is running and the engine is briefly unreachable for less than the retry budget
> **When** the engine becomes reachable again
> **Then** the game continues to its result, the demo viewer sees no error, and no move is missing or doubled
>
> — `spec.md §5, AC-08, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `RetryBudget` with plain constructor parameters (`Clock`, `Random`, budget, initial and max backoff) — T12 feeds them from properties — `session-service/src/main/java/com/tictactoe/session/domain/RetryBudget.java`
- [ ] Record a failure (the first one sets the deadline); ask for the next wait (empty when no attempt may start); clamp the last wait so the final attempt starts exactly at the deadline; reset
- [ ] `RetryBudgetTest` with `MutableClock` and a seeded `Random` — `session-service/src/test/java/com/tictactoe/session/domain/RetryBudgetTest.java`

## Edge cases

| Case | Behaviour |
|---|---|
| Next jittered wait would cross the deadline | Shortened so the final attempt starts exactly at the deadline |
| Failure of the final attempt at the deadline | No further wait: budget spent |
| Jitter | Uniform in [0, current step]; step 100 ms → 200 → 400 → 800 → 1000 (cap) |
| Confirmed move, then a new failure | Fresh deadline (reset) |

## Definition of Done

- [ ] RetryBudget unit tests with a fake Clock and seeded Random show a final attempt starting exactly at first-failure + 5 s, no attempt after it, backoff 100 ms doubling and capped at 1 s, and a reset after a confirmed move.
- [ ] `RetryBudgetTest` passes, incl. the deadline-clamped final attempt and the cap
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
