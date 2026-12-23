---
id: T10
title: "Put the move origin, each player's language model and startedAt/endedAt on the move event and session details"
layer: "ports"
deps: ["T01"]
blocks: ["T14", "T16", "T19"]
acs: ["AC-01", "AC-04", "AC-12"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/adapters/in/web/dto/MoveEventDto.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/dto/SessionDetailsDto.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/dto/MoveOriginDto.java", "session-service/src/test/java/com/tictactoe/session/adapters/in/web/"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # measured: 44 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T10 — Origin and language models on the wire

## Place in the sequence

- **Blocked by:** T01 — `MoveOrigin`, Session language models · **Blocks:** T14, T16 — slice tests, T19 — system test · **Wave:** 2.
- **Lane:** shares `adapters/in/web/` test dir with T11 — different files; own lane otherwise.

## Why (user story)

> **As a** demo viewer
> **I want** to see, for every move, whether its cell came from the strategy itself, the language model's answer or a fallback move, with the attempts and thinking time, and to see that a model player is thinking while I wait
> **So that** a slow or failing model never looks like a stuck board, and a fallback move is never mistaken for the model's choice
>
> — `spec.md §4, US-02, verbatim` · full text: [spec.md](../spec.md)

What the page and the reviewer read: an `origin` on every move, live and replayed, and the language model per player in the details.

## Inlined context

> The `move` event and the session details' move list carry it, so the existing replay delivers it after any reload (AC-12). … No new `FeedEvent` variant, no event without an id, no change to `SessionFeed` locking.
>
> — `adr/0006, Decision outcome + Consequences, abridged` · full text: [ADR-0006](../adr/0006-carry-the-move-origin-on-every-confirmed-move-and-derive-the-thinking-state-on-the-page.md)

> **Never in the payload:** the raw answer, the prompt, the per-attempt unusable reasons, the provider's error text, the key (AC-16). The `errored` payload is `SessionError` — five new kinds, `rule` always null for them.
>
> — `contracts/events.md, Event: move, abridged` · full text: [events.md](../contracts/events.md)

**Fallback:** insufficient or contradicted by the code → read [openapi.yaml](../contracts/openapi.yaml) and [events.md](../contracts/events.md). Do not guess.

## Data delta

No DB changes. Reads `ConfirmedMove.origin`, `Session.languageModelX/O`, `startedAt`, `endedAt` (all stored, T01 / auto-play-game).

## API contract

- `MoveOrigin` (new schema): `{kind: STRATEGY|MODEL|FALLBACK, attempts: int|null (1..3), thinkingTimeMs: int|null (0..10000, truncated ms), fallbackReason: NO_USABLE_ANSWER|NO_ANSWER_IN_TIME|PROVIDER_TEMPORARILY_UNAVAILABLE|null}` — all four keys always present (null, not omitted).
- `MoveEvent` (`event: move`, `id: <seq>`): + required `origin`.
- `ConfirmedMove` in details: + required `origin`.
- `SessionDetails` (`getSession`, also the `createSession` 201 and `startSimulation` 202 bodies): + `languageModelX`, `languageModelO` (string|null, set iff that strategy is `model`), + `startedAt`, `endedAt` (date-time|null).
- `SessionError.kind`: + `PROVIDER_KEY_REFUSED`, `PROVIDER_CREDIT_EXHAUSTED`, `PROVIDER_MODEL_UNAVAILABLE`, `PROVIDER_FAILED`, `STRATEGY_FAILED`.

Example: `{"seq":3,"player":"X","cell":{"row":0,"col":0},"gameStatus":"IN_PROGRESS","confirmedAt":"2026-01-01T00:00:13Z","origin":{"kind":"FALLBACK","attempts":3,"thinkingTimeMs":10000,"fallbackReason":"NO_ANSWER_IN_TIME"}}`

— `contracts/openapi.yaml, schemas MoveOrigin / MoveEvent / ConfirmedMove / SessionDetails / SessionError, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-01 — happy path (wire part: details name X's language model)

> **Given** the operator has set a model provider key and offers a list of language models with one default, and a demo viewer has chosen the model strategy with the default language model for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** a new session starts with those strategies, and the session's details and the page name the language model chosen for X. X's first move is asked of that language model, and the page shows that X is thinking until the move is confirmed
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

### AC-04 — happy path: move origin

> **Given** a demo viewer is following any session, with or without a model player
> **When** each move is confirmed
> **Then** the move log shows, next to the move number, player and cell, its move origin: "strategy" for random and rule-based moves; "model" for a cell the language model chose, with the attempts (1–3 by default) and the thinking time; or "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason (no usable answer, no answer in time, or the model provider was temporarily unavailable). When attempts failed for different causes, the reason is the cause that ended the budget: "no answer in time" if the time ran out while an answer was still awaited, otherwise the cause of the last failed attempt
>
> — `spec.md §5, AC-04, verbatim` · full text: [spec.md](../spec.md)

### AC-12 — cross-context: the move origin survives a reload

> **Given** a session, with or without a model player, has confirmed moves 1 to N
> **When** a demo viewer reloads the page or opens the session's link in another tab, or a hiring reviewer asks for the session's details
> **Then** every confirmed move shows the same move origin, attempts and thinking time as were shown live, with no move missing its origin. A move whose confirmation was retried after a timeout shows its origin once
>
> — `spec.md §5, AC-12, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `MoveOriginDto` record + mapping from `MoveOrigin` (ms truncation) — `adapters/in/web/dto/`
- [ ] `MoveEventDto` + `origin`; `SessionDetailsDto` + `languageModelX/O`, `startedAt`, `endedAt`, `origin` per move
- [ ] check Jackson serializes nulls (not omitted) for these fields, as the contract requires all keys
- [ ] extend `SessionControllerTest` / `SessionStreamControllerTest`: JSON shapes for STRATEGY, MODEL, FALLBACK; replay after `Last-Event-ID` carries identical origins

## Edge cases

| Case | Behaviour |
|---|---|
| STRATEGY origin | `attempts`, `thinkingTimeMs`, `fallbackReason` are JSON `null`, keys present |
| `thinkingTime` 1840.9 ms | `thinkingTimeMs: 1840` |
| non-model player | `languageModelX: null` |
| session CREATED | `startedAt: null`, `endedAt: null` |
| errored by provider | `error.kind` new value, `rule: null`, fixed message |

## Definition of Done

- [ ] controller tests assert the exact JSON for each origin kind and the new detail fields, and pass
- [ ] replayed and live `move` payloads are byte-identical for the same move
- [ ] `./gradlew spotlessCheck compileTestJava test` green
