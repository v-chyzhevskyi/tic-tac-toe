---
id: T01
title: "Add MoveOrigin to confirmed moves, the five provider/strategy error kinds, and a language model per player to Session"
layer: "domain"
deps: []
blocks: ["T02", "T03", "T08", "T09", "T10"]
acs: ["AC-04", "AC-09", "AC-10b", "AC-12"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/MoveOrigin.java", "session-service/src/main/java/com/tictactoe/session/domain/FallbackReason.java", "session-service/src/main/java/com/tictactoe/session/domain/LanguageModelName.java", "session-service/src/main/java/com/tictactoe/session/domain/ConfirmedMove.java", "session-service/src/main/java/com/tictactoe/session/domain/ErrorReason.java", "session-service/src/main/java/com/tictactoe/session/domain/Session.java", "session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java", "session-service/src/main/java/com/tictactoe/session/app/CreateSession.java", "session-service/src/test/java/com/tictactoe/session/domain/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 74 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T01 — Add MoveOrigin to confirmed moves, the five provider/strategy error kinds, and a language model per player to Session

## Place in the sequence

- **Blocked by:** — · **Blocks:** T02 — Widen the Strategy port and make the loop choose-then-pause, T03 — ThinkingBudget, T08 — StrategyCatalog and CreateSession validation, T09 — model-session slot, T10 — origin and language models on the wire · **Wave:** 1 (pure domain values everything else stores or reads).
- **Lane:** shares `Session.java` with T09 and `SimulationRunner.java` / `CreateSession.java` with T02, T08, T09 — serialized. This task touches those two app files only to keep the build green (call-site updates).

## Why (user story)

> **As a** demo viewer
> **I want** to see, for every move, whether its cell came from the strategy itself, the language model's answer or a fallback move, with the attempts and thinking time, and to see that a model player is thinking while I wait
> **So that** a slow or failing model never looks like a stuck board, and a fallback move is never mistaken for the model's choice
>
> — `spec.md §4, US-02, verbatim` · full text: [spec.md](../spec.md)

The stored values every later task reads: an origin on each confirmed move, the new errored reasons, and each player's language model.

## Inlined context

> `ConfirmedMove` gains its `MoveOrigin`, and so do the `move` event and the session details. The existing replay-on-subscribe (auto-play-game ADR-0006) gives AC-12 for free, and an identical retry records the origin once.
>
> — `sad.md §4, strategic choice 6, abridged` · full text: [sad.md](../sad.md)

> The origin becomes part of `ConfirmedMove` and is recorded in the same atomic update as the move. An identical retry of the same `seq` finds the move already recorded and adds nothing.
>
> — `adr/0006, Decision outcome, abridged` · full text: [ADR-0006](../adr/0006-carry-the-move-origin-on-every-confirmed-move-and-derive-the-thinking-state-on-the-page.md)

> **Hard rule:** `domain` records have no Spring imports; invariants live in compact constructors and aggregate methods.
>
> — `data-model.md, Conventions followed, abridged` · full text: [data-model.md](../data-model.md)

> **Hard rule:** the `languageModel*` iff-rules are enforced twice: in `CreateSession` before the session exists (typed exceptions → 422), and in `Session.create` as an `IllegalArgumentException`, so no code path can build an inconsistent session.
>
> — `data-model.md §Session, Constraints, verbatim` · full text: [data-model.md](../data-model.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes (in-memory only, project ADR-0003). Record/field changes:

| Type / field | Type | Constraints | Change |
|---|---|---|---|
| `Session.languageModelX` / `languageModelO` | `LanguageModelName` | not null **iff** that player's strategy is `model`; immutable | added |
| `ConfirmedMove.origin` | `MoveOrigin` | not null, on every move of every session | added |
| `MoveOrigin.kind` | enum `STRATEGY`, `MODEL`, `FALLBACK` | not null | new |
| `MoveOrigin.attempts` | `Integer` | null **iff** `STRATEGY`; otherwise 1..3 | new |
| `MoveOrigin.thinkingTime` | `Duration` | null **iff** `STRATEGY`; otherwise 0..10 s, truncated to ms | new |
| `MoveOrigin.fallbackReason` | enum `NO_USABLE_ANSWER`, `NO_ANSWER_IN_TIME`, `PROVIDER_TEMPORARILY_UNAVAILABLE` | not null **iff** `FALLBACK` | new |
| `LanguageModelName` | record `(String value)` | not null, not blank; verbatim provider id, case-sensitive, may contain `/ . -` | new |
| `ErrorReason.Kind` | enum | + 5 values (below); `rule` stays null for each | altered |

> **Factories:** `MoveOrigin.strategy()`, `MoveOrigin.model(attempts, thinkingTime)`, `MoveOrigin.fallback(attempts, thinkingTime, reason)`. The compact constructor rejects every other combination.
> `record(confirmation, origin, confirmedAt)` appends with the origin in the same atomic `compute`. Recording an already-recorded `seq` with the same cell is still a no-op and **keeps the first origin**.
> Derived: `hasModelPlayer()`: `strategyX` or `strategyO` is `model`. `languageModelOf(player)`: `languageModelX` or `languageModelO`.

| `kind` | Cause | `message` |
|---|---|---|
| `PROVIDER_KEY_REFUSED` | provider 401 | "The model provider refused the key." |
| `PROVIDER_CREDIT_EXHAUSTED` | provider 402 | "The model provider credit is exhausted." |
| `PROVIDER_MODEL_UNAVAILABLE` | provider 403 or 404 | "The chosen language model is not available to this key." |
| `PROVIDER_FAILED` | any other status, or a 200 body that is not a chat completion | "The model provider failed unexpectedly." |
| `STRATEGY_FAILED` | an unexpected fault in the model strategy's own code | "The model strategy failed." |

Fixtures: `SessionFixtures.createdWithModels(strategyX, languageModelX, strategyO, languageModelO, Clock)`; `withConfirmedMoves(n)` records `MoveOrigin.strategy()` by default plus an overload taking `MoveOrigin...`; new `MoveOriginFixtures` (`strategy()`, `model(attempts, ms)`, `fallback(attempts, ms, reason)`, `worstCase()` = `fallback(3, 10_000, NO_ANSWER_IN_TIME)`), `ErrorReasonFixtures` one per new kind. Placeholder model names `test/model-a`, `test/model-b`.

— `data-model.md §Entities (Session, ConfirmedMove, MoveOrigin, ErrorReason, value types) + §Test fixtures, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface. (T10 puts these values on the wire.)

## Acceptance criteria

### AC-04 — happy path: move origin (domain part: the stored shape)

> **Given** a demo viewer is following any session, with or without a model player
> **When** each move is confirmed
> **Then** the move log shows, next to the move number, player and cell, its move origin: "strategy" for random and rule-based moves; "model" for a cell the language model chose, with the attempts (1–3 by default) and the thinking time; or "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason (no usable answer, no answer in time, or the model provider was temporarily unavailable). When attempts failed for different causes, the reason is the cause that ended the budget: "no answer in time" if the time ran out while an answer was still awaited, otherwise the cause of the last failed attempt
>
> — `spec.md §5, AC-04, verbatim` · full text: [spec.md](../spec.md)

### AC-09 — error: a permanent provider refusal (domain part: the three reasons)

> **Given** a session with a model player is running, and the model provider permanently refuses that player's requests because the key is refused, the credit is exhausted, or the chosen language model is not available to this key
> **When** the model strategy asks for a move
> **Then** no fallback move is made. The session ends as errored at once, the demo viewer is told live which of the three it was (for example "the model provider refused the key"), and the board stays at the last confirmed move
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

### AC-10b — error: any other provider failure or a model-strategy fault (domain part: the two reasons)

> **Given** a session with a model player is running
> **When** the model provider fails in a way that is neither a listed temporary failure (AC-08) nor one of the three permanent refusals (AC-09), for example a request it rejects as malformed, an unknown response class or a response it cannot have meant, or the model strategy itself fails unexpectedly
> **Then** no fallback move is made. The session ends as errored at once, the board stays at the last confirmed move, and the demo viewer is told live, in the system's own words, that the model provider failed unexpectedly or that the model strategy failed. An answer the provider delivers normally but that names no cell (including a refusal to play) is not such a failure: it is an unusable answer (AC-05)
>
> — `spec.md §5, AC-10b, verbatim` · full text: [spec.md](../spec.md)

### AC-12 — cross-context: the move origin survives a reload (domain part: recorded once)

> **Given** a session, with or without a model player, has confirmed moves 1 to N
> **When** a demo viewer reloads the page or opens the session's link in another tab, or a hiring reviewer asks for the session's details
> **Then** every confirmed move shows the same move origin, attempts and thinking time as were shown live, with no move missing its origin. A move whose confirmation was retried after a timeout shows its origin once
>
> — `spec.md §5, AC-12, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `FallbackReason` enum with plain wording per value, `MoveOrigin` record + `Kind` + three factories + compact-constructor invariants — `domain/MoveOrigin.java`, `domain/FallbackReason.java`
- [ ] `LanguageModelName` record (not null, not blank) — `domain/LanguageModelName.java`
- [ ] `ConfirmedMove` gains `origin` (not null) — `domain/ConfirmedMove.java`
- [ ] `ErrorReason.Kind` + 5 values and one static factory per new kind with the fixed message — `domain/ErrorReason.java`
- [ ] `Session.create(id, strategyX, languageModelX, strategyO, languageModelO, now)` with the iff check (`IllegalArgumentException`), accessors, `hasModelPlayer()`, `languageModelOf(player)`; `record(confirmation, origin, confirmedAt)` keeps the first origin on an identical retry — `domain/Session.java`
- [ ] Keep the build green: `SimulationRunner` passes `MoveOrigin.strategy()` to `record` for now (T02 replaces it); `CreateSession` passes `null` language models (T08 replaces it)
- [ ] Fixtures + unit tests: `MoveOriginTest`, `ErrorReasonTest` (or extend), `SessionTest` (iff rule, first origin kept, `hasModelPlayer`) — `src/test/java/.../domain/`

## Edge cases

| Case | Behaviour |
|---|---|
| `MoveOrigin(STRATEGY, 1, …)` or `MODEL` with a fallback reason | constructor throws `IllegalArgumentException` |
| `attempts` 0 or 4; `thinkingTime` negative or > 10 s | constructor throws |
| `thinkingTime` with sub-ms precision | truncated to milliseconds |
| identical retry of recorded `seq`, different origin passed | no-op; first origin kept |
| `strategyX = model` with null `languageModelX`, or `random` with a model set | `Session.create` throws `IllegalArgumentException` |
| new `ErrorReason` kinds | `rule` is null; message never mentions the engine |

## Definition of Done

- [ ] `MoveOriginTest`, `SessionTest` and the error-reason tests cover every row of the edge-case table and pass
- [ ] `domain` package still has no Spring imports (`AdaptersLayeringTest` green)
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck compileTestJava test` green
