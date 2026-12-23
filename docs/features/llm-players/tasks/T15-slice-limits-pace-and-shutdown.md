---
id: T15
title: "Slice-test the model-session limit, the pace with thinking time, Start responsiveness, shutdown mid-thought and unaffected non-model games"
layer: "tests"
deps: ["T11", "T12", "T13"]
blocks: []
acs: ["AC-13", "AC-14", "AC-17"]
files_hint: ["session-service/src/test/java/com/tictactoe/session/slice/ModelLimitSliceTest.java", "session-service/src/test/java/com/tictactoe/session/slice/ModelPaceSliceTest.java", "session-service/src/test/java/com/tictactoe/session/slice/ModelShutdownSliceTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 46 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T15 — Slice tests: limits, pace, responsiveness, shutdown

## Place in the sequence

- **Blocked by:** T11 — create API with the new 422s, T12 — wiring, T13 — test harness · **Blocks:** — · **Wave:** 6; parallel with T14, T16, T19.
- **Lane:** own lane.

## Why (user story)

> **As a** hiring reviewer
> **I want** only the offered language models to be usable, and the number of sessions with a model player running at once to be capped
> **So that** I can see that a paid dependency cannot be driven into unbounded cost
>
> — `spec.md §4, US-06, verbatim` · full text: [spec.md](../spec.md)

The timing and capacity NFRs, measured against a stub provider.

## Inlined context

> | Start responsiveness p95, any pairing | ≤ 300 ms (no provider call before the session is created) | timing assertion in the session-service slice test |
> | Game duration, non-model sessions | unchanged from auto-play-game §6 (≤ 15 s), also while 5 model sessions are thinking | slice test: random/rule-based games timed while model sessions are held at their thinking budget |
> | Model-session limit | ≤ 5 sessions with a model player created or running at once … | slice test: the 6th Start with a model player is refused |
> | Shutdown | a model wait interrupted by shutdown never produces a fallback move or an engine call; … the service stops ≤ 2 s after the shutdown signal, even while a model player is thinking | slice test interrupting a session mid-thinking |
>
> — `spec.md §6, NFR table rows, verbatim` · full text: [spec.md](../spec.md)

> - A slice limit test: the 6th Start with a model player is refused, concurrent creates never exceed 5, and a random-only Start still succeeds.
> - A slice shutdown test: close the context while the stub holds an answer, then assert no fallback, no engine call, and the context closed within 2 s.
> - Slice timing assertion on Start, p95 ≤ 300 ms, with the stub provider set to a 10 s delay (proves no provider call before the session exists).
> - Slice AC-17 test: the stub records each request's arrival, which comes right after the previous confirmation, and the next engine submit arrives about the pace minus the stub's delay later, never a full extra pace.
> - A slice test holding 5 model sessions at their thinking budget (the stub delays every answer) while random/rule-based games complete in ≤ 15 s.
> - Slice and page tests for the no-key strategies response and the refused model Start (AC-13).
>
> — `sad.md §10, QG-1/QG-3/QG-4 How verify, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read [sad.md](../sad.md) §10 and the existing `SessionLimitSliceTest` / `ConcurrencySliceTest`. Do not guess.

## Data delta

No DB changes.

## API contract

Exercised: `POST /api/v1/sessions` → `201` / `422 session.model_limit_reached` / `422 session.model_unavailable`; `GET /api/v1/strategies` (no-key shape); `POST …/start` → `202`; `GET …/events`.

## Acceptance criteria

### AC-13 — authorization: the model strategy needs the operator's key

> **Given** the operator has not set a model provider key
> **When** a demo viewer opens the game page, or anyone requests a session with the model strategy
> **Then** the page shows the model strategy as unavailable, with the reason "no model provider key is configured", and offers no language model list. A request for a session with the model strategy is refused with the same reason, and no session is created. Random and rule-based sessions start and play as before
>
> — `spec.md §5, AC-13, verbatim` · full text: [spec.md](../spec.md)

### AC-14 — domain invariant: model-session limit

> **Given** the number of sessions with at least one model player that are created or running has reached the model-session limit (5 by default; the operator may lower it to 1–4 but never raise it)
> **When** a demo viewer presses Start with a model player
> **Then** no session is created, and the demo viewer is told that too many games with a language model are running and to try again shortly. A Start without a model player is not affected by this limit (only by the running-session limit, auto-play-game AC-03)
>
> — `spec.md §5, AC-14, verbatim` · full text: [spec.md](../spec.md)

### AC-17 — domain invariant: pace includes thinking time

> **Given** a session with a model player at the default pace
> **When** a model player's move takes thinking time
> **Then** the model player's language model is asked right after the previous move is confirmed (or right after the game starts, for the first move), and the "thinking" indicator shows from that moment. Once that move is chosen, the pause before it is sent to the engine is the pace minus the thinking time already spent on it, never less than zero. A model move is never followed by a full extra pace, and moves of the random and rule-based strategies keep the pace as before
>
> — `spec.md §5, AC-17, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `ModelLimitSliceTest`: 5 model creates OK, 6th → 422 body; 20 concurrent model creates → exactly 5 × 201; random-only create still 201; a no-key context: `/strategies` no-key shape + model create → 422 `model_unavailable`, random game finishes
- [ ] `ModelPaceSliceTest`: stub delay d < pace → engine submit arrives ≈ pace − d after the previous confirmation (tolerance band), never ≈ pace + d; provider request arrives right after the previous confirmation; Start p95 ≤ 300 ms over N creates with a 10 s stub delay; 5 model sessions held at the budget while a random game finishes ≤ 15 s
- [ ] `ModelShutdownSliceTest`: stub holds the answer; close the context; assert closed ≤ 2 s, no `move` event, zero engine submits for that `seq`

## Edge cases

| Case | Behaviour |
|---|---|
| model limit full + running limit free | model create refused, non-model accepted |
| a model session finishes | its slot is free for the next model create |
| shutdown at the deadline instant | still no fallback, no engine call |

## Definition of Done

- [ ] all three test classes pass and stay deterministic over 5 consecutive runs
- [ ] combined runtime keeps the full suite ≤ 3 min
- [ ] `./gradlew spotlessCheck compileTestJava test` green
