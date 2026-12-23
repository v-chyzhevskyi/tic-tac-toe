---
id: T11
title: "Accept language models on create, return model availability from /strategies, and map the four new 422 Problems"
layer: "ports"
deps: ["T08", "T09"]
blocks: ["T15", "T16"]
acs: ["AC-03", "AC-13", "AC-14", "AC-19"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/adapters/in/web/dto/CreateSessionRequest.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/dto/StrategyCatalogDto.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/SessionController.java", "session-service/src/main/java/com/tictactoe/session/adapters/in/web/ProblemDetailsAdvice.java", "session-service/src/test/java/com/tictactoe/session/adapters/in/web/SessionControllerTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 56 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T11 — Create request, strategies response and the four new 422s

## Place in the sequence

- **Blocked by:** T08 — catalog + create validation, T09 — model-session limit · **Blocks:** T15, T16 — slice tests · **Wave:** 4.
- **Lane:** shares `SessionControllerTest.java` with T10 — serialized.

## Why (user story)

> **As a** hiring reviewer
> **I want** the system to start and play every non-model pairing exactly as before (their moves now also record the origin "strategy", AC-04) when no model provider key is set, with the model strategy visibly unavailable and the reason shown
> **So that** I can judge the submission without signing up for a paid service
>
> — `spec.md §4, US-05, verbatim` · full text: [spec.md](../spec.md)

The HTTP face of the catalog and of every create refusal.

## Inlined context

> Status codes: a broken business rule → **422**, a conflict with a resource's state → **409**, a malformed request → 400. So "language model not offered", "no model provider key is configured", "a language model named for a non-model player" and "model-session limit reached" are 422, like the existing unknown-strategy and running-session-limit refusals (the user's API status rule).
>
> — `sad.md §2, Conventions, verbatim (status codes)` · full text: [sad.md](../sad.md)

> **Hard rule:** typed domain exceptions → RFC 9457 Problem Details via one `@RestControllerAdvice` per service. Never return a 200 that carries an error body.
>
> — `CLAUDE.md, Conventions/Errors, abridged`

> **Hard rule:** the key is read only from the operator's configuration and is never accepted from a request.
>
> — `spec.md §6.1, AuthZ/AuthN impact, abridged` · full text: [spec.md](../spec.md)

**Fallback:** insufficient or contradicted by the code → read [openapi.yaml](../contracts/openapi.yaml) `listStrategies`, `createSession`. Do not guess.

## Data delta

No DB changes.

## API contract

- `GET /api/v1/strategies` → `200 StrategyCatalog` `{strategies: [...], modelStrategy: {id: "model", available, unavailableReason, languageModels, defaultLanguageModel}}`. With key: `strategies: [random, rule-based, model]`, `available: true`, `unavailableReason: null`, `languageModels` in operator order, `defaultLanguageModel` one of them. No key: `strategies: [random, rule-based]`, `available: false`, `unavailableReason: "No model provider key is configured."`, `languageModels: null`, `defaultLanguageModel: null`. No provider call.
- `POST /api/v1/sessions` body `SessionCreate {strategyX, strategyO, languageModelX?, languageModelO?}` (`additionalProperties: false`; omitted ≡ null) → `201 SessionDetails`. New errors, all `application/problem+json`:

| `code` | status | `type` | `title` | `detail` | extension |
|---|---|---|---|---|---|
| `session.model_unavailable` | 422 | `urn:tictactoe:problem:model-unavailable` | Model strategy unavailable | "No model provider key is configured." | — |
| `session.language_model_not_offered` | 422 | `urn:tictactoe:problem:language-model-not-offered` | Language model not offered | "Choose an offered language model for each model player. Offered: test/model-a, test/model-b." | `availableLanguageModels` |
| `session.language_model_not_allowed` | 422 | `urn:tictactoe:problem:language-model-not-allowed` | Language model not allowed | "A language model can be chosen only with the model strategy." | — |
| `session.model_limit_reached` | 422 | `urn:tictactoe:problem:model-session-limit-reached` | Too many games with a language model | "Too many games with a language model are running. Try again shortly." | — |

- `session.unknown_strategy`'s `availableStrategies` now includes `model` when a key is set.

— `contracts/openapi.yaml, operationIds listStrategies / createSession + schemas StrategyCatalog / ModelStrategyAvailability / SessionCreate / Problem, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-03 — error: a model that is not offered

> **Given** a model provider key is set
> **When** a session is requested with the model strategy and a language model that is not in the offered list, or with the model strategy and no language model at all
> **Then** no session is created, and anyone requesting it is told which language models are offered (a missing choice is not silently replaced by the default, except on the page, where the default is pre-selected). Likewise, a request that names a language model for a player whose strategy is not the model strategy creates no session, and the requester is told that a language model can be chosen only with the model strategy
>
> — `spec.md §5, AC-03, verbatim` · full text: [spec.md](../spec.md)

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

### AC-19 — happy path: the operator's offer reaches the page

> **Given** the operator has set a model provider key and an offered list of two language models with one of them as the default, and has started the system
> **When** a demo viewer opens the game page and chooses the model strategy for a player
> **Then** the page offers exactly those two language models, in the operator's order, with the default pre-selected, and a session started with them names the chosen language model in its details
>
> — `spec.md §5, AC-19, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `CreateSessionRequest` + `languageModelX`, `languageModelO`; unknown properties (e.g. an `apiKey` field) → 400 as today
- [ ] `StrategyCatalogDto` + `modelStrategy` (`ModelStrategyAvailabilityDto`)
- [ ] `SessionController` passes the four fields to `CreateSession`
- [ ] `ProblemDetailsAdvice`: four handlers per the table
- [ ] `SessionControllerTest`: catalog with/without key; each 422 exact body; a create with a model player and a create without on a full model limit

## Edge cases

| Case | Behaviour |
|---|---|
| body with `"apiKey": "…"` | 400 `session.invalid_request` (`additionalProperties: false`); never bound |
| `languageModelX: ""` | treated as not offered → 422 not_offered |
| no key + `strategyX: model` + bad model | 422 `model_unavailable` (step 2 wins) |
| model limit full, random-only create | 201 |

## Definition of Done

- [ ] `SessionControllerTest` asserts each new Problem body exactly and both catalog shapes, and passes
- [ ] no 200 carries an error body
- [ ] `./gradlew spotlessCheck compileTestJava test` green
