---
id: T06
title: "Implement ModelStrategy behind a LanguageModel port: attempt on a helper thread, retry with the reason, fallback, or StrategyFailure"
layer: "app"
deps: ["T02", "T03", "T04"]
blocks: ["T07", "T12"]
acs: ["AC-04", "AC-05", "AC-07", "AC-08", "AC-09", "AC-10b"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/app/ModelStrategy.java", "session-service/src/main/java/com/tictactoe/session/app/LanguageModel.java", "session-service/src/main/java/com/tictactoe/session/app/ModelOutcome.java", "session-service/src/main/java/com/tictactoe/session/app/ModelPrompt.java", "session-service/src/test/java/com/tictactoe/session/app/ModelStrategyTest.java", "session-service/src/test/java/com/tictactoe/session/app/FakeLanguageModel.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 76 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T06 — Implement ModelStrategy behind a LanguageModel port

## Place in the sequence

- **Blocked by:** T02 — widened Strategy port, T03 — ThinkingBudget, T04 — AnswerReader · **Blocks:** T07 — Together adapter (implements the port defined here), T12 — wiring · **Wave:** 3.
- **Lane:** own lane.

## Why (user story)

> **As a** demo viewer
> **I want** an unusable or late answer to be asked again within the thinking budget, and then replaced by a fallback move
> **So that** the game still reaches a win or a draw at a predictable pace
>
> — `spec.md §4, US-03, verbatim` · full text: [spec.md](../spec.md)

The model strategy itself, tested entirely against a fake `LanguageModel` and `MutableClock`.

## Inlined context

> - **ModelStrategy** implements Strategy: prompt → attempt on a helper virtual thread → AnswerReader → model move, retry with reason, fallback, or StrategyFailure (ADR-0003, ADR-0004)
> - **LanguageModel** (port) `ModelOutcome ask(LanguageModelName, ModelPrompt)`
> - **ModelOutcome** sealed: Answer(text) | Temporary(cause) | Permanent(kind) | Unexpected (ADR-0004)
>
> — `sad.md §5, Internal decomposition (app/), verbatim` · full text: [sad.md](../sad.md)

> - `ModelStrategy` runs each provider call on a helper virtual thread and waits on it with a timeout of min(attempt limit, time left).
> - On timeout it cancels the call and counts a temporary failure ("no answer in time"), so a late answer is never read.
> - When attempts or time run out, it picks a uniformly random empty cell with the seedable `Random` and returns origin "fallback".
> - An interrupt of the session thread cancels the call and propagates `InterruptedException`, with no fallback (spec §6 Shutdown).
>
> — `adr/0003, Decision outcome, abridged` · full text: [ADR-0003](../adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md)

> | Provider result | Class | Reason shown |
> |---|---|---|
> | 200 with one message (also empty, cut off, refusing) | Answer → `AnswerReader` | — |
> | No connection, attempt timed out, 429, 500, 503, 504, 524, 529 | Temporary (one attempt) | fallback reason "the model provider was temporarily unavailable", or "no answer in time" for a timeout |
> | 401 / 402 / 403, 404 | Permanent | key refused / credit exhausted / model not available to this key |
> | any other status, or a 200 not a chat completion | Unexpected | "the model provider failed unexpectedly" |
> | An exception in our own model-strategy code | Model-strategy fault | "the model strategy failed" |
>
> — `adr/0004, Decision outcome table, abridged` · full text: [ADR-0004](../adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md)

> **Prompt content:** The board numbered 1–9 row by row, the player's mark, the strict answer schema and, on a retry, why the last answer was unusable. Nothing else: no session id, no game id, no personal data (spec §6.1).
> **Time and test seams:** `ModelStrategy` gets the `Clock`, an `Executor` for its helper threads, the `Random` (fallback cell) and the `LanguageModel` port. Unit tests use `MutableClock` and a fake `LanguageModel`.
> **Logging:** one INFO line per model attempt (move number, attempt, outcome class, duration), one per fallback move with its reason. **Never** the key, the prompt, the raw answer or the provider's error text (AC-16).
>
> — `sad.md §8, Prompt content / Time and test seams / Logging, abridged` · full text: [sad.md](../sad.md)

> **Hard rule (shutdown):** a model wait interrupted by shutdown never produces a fallback move or an engine call. When the deadline and the interrupt coincide, the interrupt wins.
>
> — `spec.md §6, Shutdown` + `sad.md §6, Cross-cutting shutdown flow, abridged` · full text: [spec.md](../spec.md)

**Fallback:** insufficient or contradicted by the code → read [ADR-0003](../adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md), [ADR-0004](../adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md), [ADR-0005](../adr/0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly.md). Do not guess.

## Data delta

No DB changes. `ModelOutcome`, `ModelPrompt` and the raw answer are one attempt's input and result, never stored (`data-model.md §Not part of the stored model`).

## API contract

Internal — no API surface. (The wire request is T07's.)

## Acceptance criteria

### AC-04 — happy path: move origin (model / fallback origins)

> **Then** the move log shows … "model" for a cell the language model chose, with the attempts (1–3 by default) and the thinking time; or "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason (no usable answer, no answer in time, or the model provider was temporarily unavailable). When attempts failed for different causes, the reason is the cause that ended the budget: "no answer in time" if the time ran out while an answer was still awaited, otherwise the cause of the last failed attempt
>
> — `spec.md §5, AC-04, abridged (Then clause)` · full text: [spec.md](../spec.md)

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

### AC-10b — error: any other provider failure or a model-strategy fault

> **Given** a session with a model player is running
> **When** the model provider fails in a way that is neither a listed temporary failure (AC-08) nor one of the three permanent refusals (AC-09), for example a request it rejects as malformed, an unknown response class or a response it cannot have meant, or the model strategy itself fails unexpectedly
> **Then** no fallback move is made. The session ends as errored at once, the board stays at the last confirmed move, and the demo viewer is told live, in the system's own words, that the model provider failed unexpectedly or that the model strategy failed. An answer the provider delivers normally but that names no cell (including a refusal to play) is not such a failure: it is an unusable answer (AC-05)
>
> — `spec.md §5, AC-10b, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `LanguageModel` port, `ModelOutcome` sealed (`Answer(String text)`, `Temporary(Cause)`, `Permanent(Kind KEY_REFUSED|CREDIT_EXHAUSTED|MODEL_UNAVAILABLE)`, `Unexpected`), `ModelPrompt(Board, Player, Optional<String> lastUnusableReason)` with the 1–9 numbering — `app/`
- [ ] `ModelStrategy(LanguageModelName, LanguageModel, Clock, Executor, Random, budget factory)` implements `Strategy`: new `ThinkingBudget` at `choose` entry; loop `while budget.canAttempt()`: submit `ask` to the executor, `future.get(budget.nextWait())`; `TimeoutException` → cancel + `onAttemptTimedOut()`; `Answer` → `AnswerReader`; usable → `ProposedMove(cell, MoveOrigin.model(attempts, elapsed))`; unusable → reason into next prompt; `Temporary` → next attempt at once; `Permanent`/`Unexpected` → `throw new StrategyFailure(ErrorReason.…)`
- [ ] budget spent → random empty cell → `MoveOrigin.fallback(attemptsUsed, elapsed, budget.fallbackReason())`
- [ ] `InterruptedException` → cancel the future, rethrow, no fallback; any other own exception → `StrategyFailure(ErrorReason.strategyFailed())`
- [ ] INFO log per attempt (move, attempt, class, duration) and per fallback; never prompt/answer text
- [ ] `FakeLanguageModel` (scripted outcomes, optional blocking until released) + `ModelStrategyTest` with `MutableClock`

## Edge cases

| Case | Behaviour |
|---|---|
| unusable, then usable on attempt 2 | origin MODEL, attempts 2; prompt 2 carries the reason |
| 3 × unusable | FALLBACK, `NO_USABLE_ANSWER`, attempts 3 |
| 429, then usable | MODEL, attempts 2; no wait between attempts |
| fake blocks past the attempt limit | call cancelled; counts as `NO_ANSWER_IN_TIME`; a late answer is never read |
| deadline passes while awaiting | FALLBACK `NO_ANSWER_IN_TIME`, thinking time = budget exactly |
| `Permanent(KEY_REFUSED)` on attempt 2 | `StrategyFailure(PROVIDER_KEY_REFUSED)`; no fallback |
| `Unexpected` | `StrategyFailure(PROVIDER_FAILED)` |
| our own code throws (e.g. NPE in prompt builder) | `StrategyFailure(STRATEGY_FAILED)` |
| interrupt while awaiting, also at the deadline | `InterruptedException`, no fallback, future cancelled |
| asked only of its own `LanguageModelName` | the fake records only that name |

## Definition of Done

- [ ] `ModelStrategyTest` passes every edge-case row with no real waiting beyond test-thread hand-offs
- [ ] at most `attempts` calls to the fake per move (≤ 3)
- [ ] no log line contains the prompt or answer text (assert with a captured appender)
- [ ] `./gradlew spotlessCheck compileTestJava test` green
