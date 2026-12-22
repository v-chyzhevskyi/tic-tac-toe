---
id: T11
title: "End a session honestly on engine failure: bounded retry, refusals, lost game"
layer: "app"
deps: ["T06", "T10"]
blocks: ["T12"]
acs: ["AC-07", "AC-07b", "AC-07c", "AC-08", "AC-09", "AC-13"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java", "session-service/src/test/java/com/tictactoe/session/app/SimulationRunnerTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 70 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T11 — End a session honestly on engine failure: bounded retry, refusals, lost game

## Place in the sequence

- **Blocked by:** T06 — Implement the 5 s per-move RetryBudget with capped, jittered backoff, T10 — Run each session's game on a virtual thread: create, choose, submit, record, pace · **Blocks:** T12 — Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor · **Wave:** 5 (after T06, T10).
- **Lane:** shares `session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java`, `session-service/src/test/java/com/tictactoe/session/app/SimulationRunnerTest.java` with T10 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** a plain-language error when the game cannot continue
> **So that** I never watch a stuck board or a move made up on a player's behalf
>
> — `spec.md §4, US-04, verbatim` · full text: [spec.md](../spec.md)

> **As a** hiring reviewer
> **I want** a move retried after a timeout to land at most once and never to fail a healthy game
> **So that** I can trust the system over an unreliable network
>
> — `spec.md §4, US-06, verbatim` · full text: [spec.md](../spec.md)

Honest failure: retry within the budget, never retry a refusal, never make up a move, and say live why the session ended.

## Inlined context

> 3. On a refusal, a lost game or a spent budget, end the session as errored with a plain-language reason and stop. A strategy is never asked again under the same `seq` (AC-07b).
>
> — `adr/0004-run-each-simulation-on-its-own-virtual-thread.md Decision outcome, step 3, verbatim` · full text: [0004-run-each-simulation-on-its-own-virtual-thread.md](../adr/0004-run-each-simulation-on-its-own-virtual-thread.md)

> - **Reset:** the budget resets after each confirmed move and applies separately to the create-game call.
>
> — `adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md Decision outcome, reset, verbatim` · full text: [0005-retry-engine-calls-within-a-5s-per-move-deadline.md](../adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md)

> | Engine failure → session reason | *Feature:* engine refusal → errored with the engine's rule named in plain language (AC-07b). Unknown game → "the game engine lost this game" (AC-09). Budget spent → "the game engine is unavailable" (AC-07, AC-07c) | [ADR-0005](adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md) |
>
> — `sad.md §8, Engine failure → session reason, verbatim` · full text: [sad.md](../sad.md)

> ENGINE_UNAVAILABLE → "The game engine is unavailable.", rule null · GAME_LOST → "The game engine lost this game.", rule null · RULE_REFUSED → message = the engine Problem's `detail`, rule = its `type`.
>
> — `contracts/events.md §Event: errored, abridged` · full text: [events.md](../contracts/events.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes. Writes `Session.state` → ERRORED, `error` (`ErrorReason`), `endedAt`; `gameStatus` stays as last confirmed; `gameId` may stay null (AC-07c).

— `data-model.md §Entities, Session + ErrorReason, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface. Consumes the `EnginePort` outcomes from T07.

## Acceptance criteria

### AC-07 (US-04) — error

> **Given** a session is running and the engine stays unreachable beyond the per-move retry budget (§6 Retry tolerance)
> **When** the session cannot get its next move confirmed
> **Then** the session ends as errored, the demo viewer sees a plain-language reason live, the board stays at the last confirmed move, and no move is made up on a player's behalf
>
> — `spec.md §5, AC-07, verbatim` · full text: [spec.md](../spec.md)

### AC-07b (US-04) — error: the engine refuses a move

> **Given** a session is running
> **When** the engine refuses the session's move under a game rule or a move-number rule
> **Then** the session ends as errored at once (no retry), the demo viewer sees the broken rule named in plain language live, the board stays at the last confirmed move, and the strategy is never asked for a different move under the same move number; a failure of the engine itself (no connection, no answer in time, an internal engine failure) is not a refusal and is retried within the retry budget (AC-07, AC-08)
>
> — `spec.md §5, AC-07b, verbatim` · full text: [spec.md](../spec.md)

### AC-07c (US-04) — error: engine unavailable at Start

> **Given** the engine is unreachable
> **When** a demo viewer presses Start
> **Then** the session is still created and its simulation started straight away and the page follows it; once the retry budget is spent the session ends as errored and the demo viewer is told live "the game engine is unavailable", with no move shown
>
> — `spec.md §5, AC-07c, verbatim` · full text: [spec.md](../spec.md)

### AC-08 (US-04) — error: transient outage

> **Given** a session is running and the engine is briefly unreachable for less than the retry budget
> **When** the engine becomes reachable again
> **Then** the game continues to its result, the demo viewer sees no error, and no move is missing or doubled
>
> — `spec.md §5, AC-08, verbatim` · full text: [spec.md](../spec.md)

### AC-09 (US-04) — cross-context

> **Given** a session is running and the engine no longer knows that session's game (for example, it restarted and lost its in-memory state)
> **When** the session submits its next move
> **Then** the session ends as errored and the demo viewer is told "the game engine lost this game" — not a generic "not found"
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

### AC-13 (US-06) — domain invariant: a move number is applied at most once

> **Given** a game whose last confirmed move is N, and move K (K ≤ N) was applied by the engine but its confirmation was lost to a timeout
> **When** the session sends move K again with the same cell
> **Then** the engine applies it only once, the retry receives the original confirmation — the board and game status as they were right after move K — and the session records move K exactly once
>
> — `spec.md §5, AC-13, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] Wrap create-game and each submit in a retry loop with a fresh `RetryBudget` (T06) per call; waits go through `Pacer` — `session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java`
- [ ] Unavailable → record failure, wait, resend the **identical** move (same seq, same cell); budget spent → error ENGINE_UNAVAILABLE
- [ ] Refused → error RULE_REFUSED at once (no retry, strategy not asked again); game lost → error GAME_LOST
- [ ] Error = session update (releases the slot, T08) + `errored` published under the feed lock
- [ ] Failure tests in `session-service/src/test/java/com/tictactoe/session/app/SimulationRunnerTest.java`

## Edge cases

| Case | Behaviour |
|---|---|
| Engine down at Start | Create-game retried within its own budget, then ERRORED "The game engine is unavailable." with 0 moves and `gameId` null (AC-07c) |
| Move applied but confirmation lost | Identical retry gets the original confirmation; recorded once; no error shown (AC-13, AC-08) |
| 409/422 refusal | Exactly one engine call for that seq; reason names the rule (AC-07b) |
| 404 mid-game | "The game engine lost this game." (AC-09) |
| Any failure path | No `move` event for an unconfirmed seq; board stays at the last confirmed move |

## Definition of Done

- [ ] SimulationRunner unit tests with a fake EnginePort, MutableClock and fake Pacer show a ≈3 s outage absorbed with no error, a ≈7 s outage ending ENGINE_UNAVAILABLE ≤ 6.5 s after the first failure, a refusal ending RULE_REFUSED after exactly one call, 404 ending GAME_LOST, a lost-then-replayed confirmation recorded once, and the strategy asked once per seq.
- [ ] All failure cases above pass in `SimulationRunnerTest` without real sleeps
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
