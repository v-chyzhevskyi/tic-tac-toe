---
id: T08
title: "Inject strategies into StrategyCatalog with model availability, and validate language models and the no-key rule in CreateSession"
layer: "app"
deps: ["T01", "T02", "T05"]
blocks: ["T11", "T12"]
acs: ["AC-03", "AC-13", "AC-15", "AC-19"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/strategy/StrategyCatalog.java", "session-service/src/main/java/com/tictactoe/session/domain/LanguageModelNotOfferedException.java", "session-service/src/main/java/com/tictactoe/session/domain/LanguageModelNotAllowedException.java", "session-service/src/main/java/com/tictactoe/session/domain/ModelUnavailableException.java", "session-service/src/main/java/com/tictactoe/session/app/CreateSession.java", "session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java", "session-service/src/main/java/com/tictactoe/session/config/SessionConfig.java", "session-service/src/test/java/com/tictactoe/session/domain/strategy/StrategyCatalogTest.java", "session-service/src/test/java/com/tictactoe/session/app/CreateSessionTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 58 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T08 — StrategyCatalog with model availability, and CreateSession validation

## Place in the sequence

- **Blocked by:** T01 — `LanguageModelName`, Session language models; T02 — widened port; T05 — `ModelProperties` · **Blocks:** T11 — create/catalog web API, T12 — wiring · **Wave:** 3.
- **Lane:** shares `CreateSession.java` with T09 and `SimulationRunner.java` / `SessionConfig.java` with T02, T12 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** to choose the model strategy for X, for O or for both, and a language model for each such player from the offered list, with the default already selected
> **So that** I can start model against model, or random against model, with one press
>
> — `spec.md §4, US-01, verbatim` · full text: [spec.md](../spec.md)

The allow-list that knows whether `model` exists, which language models are offered, and refuses anything else before a session exists.

## Inlined context

> `StrategyCatalog` stops constructing its strategies itself. `config` builds the strategy list and hands it in: random, rule-based and, only when a key is configured, one model strategy per offered language model. So `domain` never depends on `app`, and `AdaptersLayeringTest` keeps passing.
>
> — `sad.md §5, Building block view, verbatim (4th bullet)` · full text: [sad.md](../sad.md)

> *StrategyCatalog* injected strategies; resolves (strategy, language model); knows model availability. *CreateSession* validates language models and the no-key rule; reserves a model-session slot (AC-03, AC-13, AC-14).
>
> — `sad.md §5, Internal decomposition, abridged` · full text: [sad.md](../sad.md)

> Checked in this order, and a refused create leaves no session and no slot:
> 1. a strategy field missing → 400 `session.invalid_request`;
> 2. a strategy is `model` and no model provider key is configured → 422 `session.model_unavailable` (AC-13);
> 3. a strategy is not offered → 422 `session.unknown_strategy`, with `availableStrategies`;
> 4. for X, then O: the strategy is `model` and the language model is missing or not in the offered list → 422 `session.language_model_not_offered`, with `availableLanguageModels` (AC-03, AC-15). A missing choice is **never** replaced by the default here;
> 5. for X, then O: a language model is named for a player whose strategy is not `model` → 422 `session.language_model_not_allowed` (AC-03);
> 6.–7. running-session limit, then model-session limit (T09).
>
> — `contracts/openapi.yaml, operationId createSession, description, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

> Without a key, `model` is refused with "no model provider key is configured" (`ModelUnavailableException`), not as an unknown strategy, so the page and a crafted request get the same reason (AC-13).
>
> — `data-model.md §Session, strategyX/strategyO, abridged` · full text: [data-model.md](../data-model.md)

Breakdown snapshot: `StrategyCatalog(Random)` builds `random` and `rule-based` itself; `SimulationRunner.strategyFor` calls `catalog.resolve(StrategyName)` — it must now resolve `(strategy, session.languageModelOf(player))`. Tests may wire a fake `Strategy` for `model` (the real `ModelStrategy` arrives through T12).

**Fallback:** insufficient or contradicted by the code → read [openapi.yaml](../contracts/openapi.yaml) `createSession`, [data-model.md](../data-model.md). Do not guess.

## Data delta

No DB changes. Reads `Session.languageModelX/O` (T01). `StrategyName` catalog keys are now `random`, `rule-based` and, only with a key, `model`. `LanguageModelName` membership in the offered list is checked by `StrategyCatalog` against `ModelProperties` (configuration, not data).

— `data-model.md §Session value types, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal here (the 422 mapping is T11). The exceptions carry what the Problems need: `LanguageModelNotOfferedException(List<String> offered)`, `LanguageModelNotAllowedException`, `ModelUnavailableException(String reason = "No model provider key is configured.")`.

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

### AC-15 — authorization: only offered models reach the provider

> **Given** the operator offers a list of language models
> **When** any session is created, through the page or otherwise
> **Then** the model provider is only ever asked to use a language model from that list, and no request can make the system call a model that the operator did not offer (AC-03)
>
> — `spec.md §5, AC-15, verbatim` · full text: [spec.md](../spec.md)

### AC-19 — happy path: the operator's offer reaches the page (catalog part: order + default)

> **Given** the operator has set a model provider key and an offered list of two language models with one of them as the default, and has started the system
> **When** a demo viewer opens the game page and chooses the model strategy for a player
> **Then** the page offers exactly those two language models, in the operator's order, with the default pre-selected, and a session started with them names the chosen language model in its details
>
> — `spec.md §5, AC-19, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] three typed exceptions — `domain/`
- [ ] `StrategyCatalog(Map<String,Strategy> base, ModelAvailability)` where availability = available + reason, or offered list (ordered) + default + one `Strategy` per offered model; `names()`, `modelAvailability()`, `validate(...)`, `resolve(StrategyName, LanguageModelName)` — `domain/strategy/StrategyCatalog.java`
- [ ] `CreateSession.execute(strategyX, languageModelX, strategyO, languageModelO)` in the contract's order 2–5, then `Session.create` — `app/CreateSession.java`
- [ ] `SimulationRunner.strategyFor` resolves with `session.languageModelOf(player)`
- [ ] `SessionConfig.strategyCatalog` builds the base map (no model strategies yet — T12 adds them) and passes no-key availability when `ModelProperties.apiKey()` is absent
- [ ] `StrategyCatalogTest`, `CreateSessionTest`: every row below

## Edge cases

| Case | Behaviour |
|---|---|
| no key, `strategyX = model` | `ModelUnavailableException` before unknown-strategy check; nothing stored |
| key, `model` with `languageModelX` null | `LanguageModelNotOfferedException` listing offered in order — **not** defaulted |
| key, `model` with `test/model-z` | `LanguageModelNotOfferedException` |
| `random` with `languageModelX` set | `LanguageModelNotAllowedException` |
| model name differs only in case | not offered (exact match) |
| model vs model, different offered models | accepted; each player resolves to its own model's strategy |

## Definition of Done

- [ ] `StrategyCatalogTest`, `CreateSessionTest` cover every edge-case row and pass
- [ ] existing random/rule-based create path unchanged (auto-play-game tests green)
- [ ] `domain` does not import `app` (`AdaptersLayeringTest` green)
- [ ] `./gradlew spotlessCheck compileTestJava test` green
