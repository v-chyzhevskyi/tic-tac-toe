---
id: T03
title: "Implement ThinkingBudget: one deadline, attempts, per-attempt wait and the fallback-reason rule"
layer: "domain"
deps: ["T01"]
blocks: ["T06"]
acs: ["AC-04", "AC-07"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/ThinkingBudget.java", "session-service/src/test/java/com/tictactoe/session/domain/ThinkingBudgetTest.java"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "S"   # measured: 36 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T03 — Implement ThinkingBudget: one deadline, attempts, per-attempt wait and the fallback-reason rule

## Place in the sequence

- **Blocked by:** T01 — MoveOrigin (`FallbackReason`) · **Blocks:** T06 — ModelStrategy · **Wave:** 2; runs in parallel with T02, T04.
- **Lane:** own lane.

## Why (user story)

> **As a** demo viewer
> **I want** an unusable or late answer to be asked again within the thinking budget, and then replaced by a fallback move
> **So that** the game still reaches a win or a draw at a predictable pace
>
> — `spec.md §4, US-03, verbatim` · full text: [spec.md](../spec.md)

The pure arithmetic of "how much may this move still spend, and why did it run out".

## Inlined context

> - A pure `ThinkingBudget` in `domain` holds the deadline (asked-at + thinking time), the attempts used, and the cause of the last failed attempt. It works against an injected `Clock`, like `RetryBudget`.
> - `ModelStrategy` … waits on it with a timeout of min(attempt limit, time left).
> - When attempts or time run out … The reason is "no answer in time" if the deadline passed while an answer was awaited, otherwise the cause of the last failed attempt (AC-04).
>
> — `adr/0003, Decision outcome, abridged` · full text: [ADR-0003](../adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md)

> `NO_ANSWER_IN_TIME` if the deadline passed while an answer was awaited, else the cause of the last failed attempt (an unusable answer → `NO_USABLE_ANSWER`; a temporary failure → `PROVIDER_TEMPORARILY_UNAVAILABLE`; an attempt cut at the attempt limit → `NO_ANSWER_IN_TIME`).
>
> — `data-model.md §MoveOrigin, fallbackReason, abridged` · full text: [data-model.md](../data-model.md)

> Thinking budget per model move: ≤ 3 attempts and ≤ 10 s from the moment the move is asked … The operator may lower both (1–3 attempts, 1–10 s, defaults 3 and 10 s) but never raise them. Measurement: slice tests against a stubbed provider with a controlled clock (no real waiting).
>
> — `spec.md §6, Thinking budget per model move, abridged` · full text: [spec.md](../spec.md)

Attempt limit: 5 s by default, configurable 1–10 s and never above the thinking time (`sad.md §4`, choice 3).

**Fallback:** insufficient or contradicted by the code → read [adr/0003](../adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md), [data-model.md](../data-model.md), and the existing `domain/RetryBudget.java` for the house style. Do not guess.

## Data delta

No DB changes. `ThinkingBudget` is runtime state for **one** move, like `RetryBudget` (`data-model.md §Not part of the stored model`).

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-07 — domain invariant: the thinking budget

> **Given** a model player's move has used all its attempts (3 by default), or its thinking time (10 s by default), without a usable answer, whichever comes first
> **When** the thinking budget runs out, including while an answer is still awaited
> **Then** the model strategy makes a fallback move at once, no later answer to that move is used, and the move is shown with origin "fallback" and its reason. The thinking time of a model move or a fallback move never exceeds the thinking budget
>
> — `spec.md §5, AC-07, verbatim` · full text: [spec.md](../spec.md)

### AC-04 — happy path: move origin (the fallback-reason rule only)

> … or "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason (no usable answer, no answer in time, or the model provider was temporarily unavailable). When attempts failed for different causes, the reason is the cause that ended the budget: "no answer in time" if the time ran out while an answer was still awaited, otherwise the cause of the last failed attempt
>
> — `spec.md §5, AC-04, abridged (fallback clause)` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `ThinkingBudget(Clock, Instant askedAt, int attempts, Duration thinkingTime, Duration attemptLimit)` — `domain/ThinkingBudget.java`
- [ ] `boolean canAttempt()` (attempts left **and** time left), `Duration nextWait()` = min(attemptLimit, deadline − now), `void onUnusable()`, `onTemporary()`, `onAttemptTimedOut()`, `int attemptsUsed()`, `Duration elapsed()` capped at the thinking time, `FallbackReason fallbackReason()`
- [ ] `ThinkingBudgetTest` with `MutableClock`: all cases below

## Edge cases

| Case | Behaviour |
|---|---|
| 3 unusable answers in 2 s | `canAttempt()` false; reason `NO_USABLE_ANSWER`; attempts 3 |
| unusable, unusable, then temporary | reason `PROVIDER_TEMPORARILY_UNAVAILABLE` (last cause) |
| deadline passes while attempt 2 is awaited | reason `NO_ANSWER_IN_TIME`, even if attempt 1 was unusable |
| 8 s used, attempt limit 5 s | `nextWait()` = 2 s |
| clock past the deadline | `elapsed()` = thinking time exactly (never above), `nextWait()` ≤ 0 → `canAttempt()` false |
| configured attempts 1, thinking 1 s | honoured (lower bounds) |

## Definition of Done

- [ ] `ThinkingBudgetTest` passes every edge-case row with no real waiting
- [ ] no Spring import in the class
- [ ] `./gradlew spotlessCheck compileTestJava test` green
