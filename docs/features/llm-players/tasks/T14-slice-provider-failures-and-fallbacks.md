---
id: T14
title: "Slice-test every provider class end to end: retries, fallbacks, errored reasons, the 27-call worst case and an engine refusal of a model move"
layer: "tests"
deps: ["T10", "T12", "T13"]
blocks: []
acs: ["AC-05", "AC-07", "AC-08", "AC-09", "AC-10", "AC-10b", "AC-11"]
files_hint: ["session-service/src/test/java/com/tictactoe/session/slice/ProviderFailureSliceTest.java", "session-service/src/test/java/com/tictactoe/session/slice/ModelMoveSliceTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 73 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T14 — Slice tests: provider classes, fallbacks, errored reasons

## Place in the sequence

- **Blocked by:** T10 — origin on the wire, T12 — wiring, T13 — test harness · **Blocks:** — · **Wave:** 6; parallel with T15, T16, T19.
- **Lane:** own lane (own test files).

## Why (user story)

> **As a** hiring reviewer
> **I want** every model failure (unusable answer, late answer, temporary and permanent provider failure) covered by tests that never contact the real provider
> **So that** I can check the containment in one sitting with only the test command
>
> — `spec.md §4, US-09, verbatim` · full text: [spec.md](../spec.md)

The end-to-end proof, over HTTP and SSE, that each provider result leads to exactly the specified outcome.

## Inlined context

> Slice tests, **one per row of the ADR-0004 table**: 401, 402, 403, 404, 429, 500, 503, 504, 524, 529, 400, an unknown status, a malformed 200, a connection fault, and a delay beyond the attempt limit.
> A slice worst-case game, where the stub always answers unusably, asserts exactly 27 stubbed calls and a finished game.
> A slice engine-refusal test for a model move (AC-11).
>
> — `sad.md §10, QG-1 How verify, abridged` · full text: [sad.md](../sad.md)

> | Provider result | Class | Reason shown |
> |---|---|---|
> | 200 with one message | Answer → `AnswerReader` | — |
> | No connection, timed out, 429, 500, 503, 504, 524, 529 | Temporary | fallback "the model provider was temporarily unavailable", or "no answer in time" |
> | 401 / 402 / 403, 404 | Permanent | "The model provider refused the key." / "…credit is exhausted." / "The chosen language model is not available to this key." |
> | any other status, or a 200 not a chat completion | Unexpected | "The model provider failed unexpectedly." |
> | our own code throws | Model-strategy fault | "The model strategy failed." |
>
> — `adr/0004, table, abridged` + `data-model.md §ErrorReason, messages` · full text: [ADR-0004](../adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md)

> **Brownfield gotcha:** a fault in a strategy would read as an engine failure (breaks AC-10). Mitigation: … a slice test injects a strategy fault.
>
> — `sad.md §11, brownfield gotcha row 1, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read [ADR-0004](../adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md), [sad.md](../sad.md) §6 flows 2–3, §10. Do not guess.

## Data delta

No DB changes.

## API contract

Exercised (no change): `POST /api/v1/sessions`, `POST …/start`, `GET …/events` (`move` with `origin`, `errored` with new kinds), `GET /api/v1/sessions/{id}`. Shapes per T10.

## Acceptance criteria

### AC-05 — error: an unusable answer is asked again

> **Given** a model player's language model answers with an occupied cell, a cell outside the board, or anything that does not name exactly one cell
> **When** the model strategy receives that answer within the thinking budget
> **Then** it asks the language model again, telling it why the answer was unusable. A later usable answer within the budget becomes the move, with origin "model" and the attempts it took. The engine is not asked about the unusable answers, and the demo viewer sees no error
>
> — `spec.md §5, AC-05, verbatim` · full text: [spec.md](../spec.md)

### AC-07 — domain invariant: the thinking budget

> **Given** a model player's move has used all its attempts (3 by default), or its thinking time (10 s by default), without a usable answer, whichever comes first
> **When** the thinking budget runs out, including while an answer is still awaited
> **Then** the model strategy makes a fallback move at once, no later answer to that move is used, and the move is shown with origin "fallback" and its reason. The thinking time of a model move or a fallback move never exceeds the thinking budget
>
> — `spec.md §5, AC-07, verbatim` · full text: [spec.md](../spec.md)

### AC-08 — error: a temporary provider failure

> **Given** the model provider is temporarily unavailable (it does not answer in time, is overloaded, rate-limits the request, or fails internally)
> **When** a model player's move is asked
> **Then** each such failure uses one attempt of the move's thinking budget, like an unusable answer (AC-05, AC-07), and the next attempt is asked at once, without waiting for any retry hint from the provider. The game continues, and if the provider recovers within the budget the move is the model's, with no error shown
>
> — `spec.md §5, AC-08, verbatim` · full text: [spec.md](../spec.md)

### AC-09 — error: a permanent provider refusal

> **Given** a session with a model player is running, and the model provider permanently refuses that player's requests because the key is refused, the credit is exhausted, or the chosen language model is not available to this key
> **When** the model strategy asks for a move
> **Then** no fallback move is made. The session ends as errored at once, the demo viewer is told live which of the three it was (for example "the model provider refused the key"), and the board stays at the last confirmed move
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

### AC-10 — cross-context: provider failures are not engine failures

> **Given** a session with a model player ends as errored, or a model move falls back, because of the model provider
> **When** the demo viewer sees the reason live or after a reload, or a hiring reviewer reads the session's details
> **Then** the reason names the model provider and never the engine. An engine failure in the same session is still reported as an engine failure (auto-play-game AC-07, AC-07b, AC-09), and an unexpected fault in the model strategy is reported as a model-strategy fault, not as "the game engine is unavailable"
>
> — `spec.md §5, AC-10, verbatim` · full text: [spec.md](../spec.md)

### AC-10b — error: any other provider failure or a model-strategy fault

> **Given** a session with a model player is running
> **When** the model provider fails in a way that is neither a listed temporary failure (AC-08) nor one of the three permanent refusals (AC-09), for example a request it rejects as malformed, an unknown response class or a response it cannot have meant, or the model strategy itself fails unexpectedly
> **Then** no fallback move is made. The session ends as errored at once, the board stays at the last confirmed move, and the demo viewer is told live, in the system's own words, that the model provider failed unexpectedly or that the model strategy failed. An answer the provider delivers normally but that names no cell (including a refusal to play) is not such a failure: it is an unusable answer (AC-05)
>
> — `spec.md §5, AC-10b, verbatim` · full text: [spec.md](../spec.md)

### AC-11 — cross-context: the engine rules on model moves

> **Given** a model player's move (with origin "model" or "fallback") is sent to the engine
> **When** the engine refuses it under a game rule, or the engine is unreachable beyond the retry budget
> **Then** the session ends as errored exactly as for any other strategy (auto-play-game AC-07, AC-07b). The language model is not asked again for that move number, no fallback move replaces the refused one, and only confirmed moves appear on the board
>
> — `spec.md §5, AC-11, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `ProviderFailureSliceTest` (parameterized): permanent 401/402/403/404 → `errored` kind + message, no `move`, zero engine submits; unexpected 400/413/418/malformed 200 → `PROVIDER_FAILED`; temporary 429/500/503/504/524/529/fault → one attempt each, then usable → MODEL with attempts 2; three temporaries → FALLBACK `PROVIDER_TEMPORARILY_UNAVAILABLE`
- [ ] `ModelMoveSliceTest`: unusable then usable (prompt 2 carries the reason, journal); delay > attempt limit → `NO_ANSWER_IN_TIME`; worst case always-unusable → exactly 27 stub calls and `finished`; stub engine refuses a model move (422) → `RULE_REFUSED`, stub provider not called again for that `seq`; engine unreachable → `ENGINE_UNAVAILABLE`; a strategy fault (e.g. a test `LanguageModel` bean that throws) → `STRATEGY_FAILED`, never `ENGINE_UNAVAILABLE`
- [ ] keep wall-clock short: small thinking time / attempt limit in the test profile (lower bounds 1 s)

## Edge cases

| Case | Behaviour |
|---|---|
| permanent refusal on move 3 | board stays at moves 1–2; errored names the provider |
| 200 with a refusal to play | treated as unusable (not errored) |
| fallback move refused by the engine | errored as engine; no second fallback |

## Definition of Done

- [ ] one passing test per ADR-0004 row plus the worst-case, engine-refusal and strategy-fault tests
- [ ] stub provider journal: zero requests outside loopback; ≤ 27 per game
- [ ] suite time increase stays within the ≤ 3 min budget
- [ ] `./gradlew spotlessCheck compileTestJava test` green
