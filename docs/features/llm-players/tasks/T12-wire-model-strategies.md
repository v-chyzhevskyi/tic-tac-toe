---
id: T12
title: "Wire the provider client and one ModelStrategy per offered model into the catalog, only when a key is set; pass the key to compose"
layer: "wiring"
deps: ["T06", "T07", "T08", "T09"]
blocks: ["T14", "T15", "T16", "T19", "T20"]
acs: ["AC-01", "AC-02", "AC-13", "AC-15"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/config/SessionConfig.java", "session-service/src/test/java/com/tictactoe/session/config/SessionConfigTest.java", "docker-compose.yml"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # measured: 56 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T12 — Wire the model strategies

## Place in the sequence

- **Blocked by:** T06 — ModelStrategy, T07 — Together adapter, T08 — injected catalog, T09 — model-session limit · **Blocks:** T14, T15, T16 — slice tests, T19 — system test, T20 — docs · **Wave:** 5 (the join point).
- **Lane:** shares `SessionConfig.java` with T08 — serialized.

## Why (user story)

> **As an** operator
> **I want** to set my own model provider key and the offered list of language models, with one default, in the system's configuration
> **So that** I decide which paid language models the page may use, and my key is used only where I put it
>
> — `spec.md §4, US-10, verbatim` · full text: [spec.md](../spec.md)

Turns configuration into the running feature: with a key, `model` exists and plays; without one, nothing provider-related is even constructed.

## Inlined context

> `config` builds the strategy list and hands it in: random, rule-based and, only when a key is configured, one model strategy per offered language model.
>
> — `sad.md §5, Building block view, abridged` · full text: [sad.md](../sad.md)

> `ModelStrategy` gets the `Clock`, an `Executor` for its helper threads, the `Random` (fallback cell) and the `LanguageModel` port.
>
> — `sad.md §8, Time and test seams, abridged` · full text: [sad.md](../sad.md)

> - `docker-compose.yml` passes it to the session container only (`MODEL_PROVIDER_KEY: ${MODEL_PROVIDER_KEY:-}`), and it is never baked into an image or written to a file.
> - CI sets no key, so CI always runs the no-key path plus the stubbed-provider tests.
> - **New egress.** Only from `session-service`, to `https://api.together.ai` on 443. The base URL is configuration (`model.base-url`) so that tests can point it at a local stub.
> - The provider is deliberately **not** part of health: start-up and health never call it.
>
> — `sad.md §7, Deployment view + Monitoring, abridged` · full text: [sad.md](../sad.md)

> Each model session awaits at most one call at a time … a session has **≤ 2** provider requests open at once … each on its own helper virtual thread.
>
> — `sad.md §7, Scaling thresholds, abridged` · full text: [sad.md](../sad.md)

> **Hard rule:** Constructor injection only. Config goes through `@ConfigurationProperties` in `config/`.
>
> — `CLAUDE.md, Conventions/Injection, verbatim`

**Fallback:** insufficient or contradicted by the code → read [sad.md](../sad.md) §5/§7/§8 and the current `SessionConfig`. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface of its own (makes T11's `/strategies` report `available: true` with a key).

## Acceptance criteria

### AC-01 — happy path

> **Given** the operator has set a model provider key and offers a list of language models with one default, and a demo viewer has chosen the model strategy with the default language model for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** a new session starts with those strategies, and the session's details and the page name the language model chosen for X. X's first move is asked of that language model, and the page shows that X is thinking until the move is confirmed
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

### AC-02 — happy path: model against model

> **Given** a model provider key is set, and a demo viewer has chosen the model strategy for both players, with a different offered language model for each
> **When** the demo viewer presses Start and the game is played out
> **Then** each player's moves are asked only of its own language model, and the game ends with a win or a draw shown as before
>
> — `spec.md §5, AC-02, verbatim` · full text: [spec.md](../spec.md)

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

## Checklist

- [ ] `@EnableConfigurationProperties(ModelProperties.class)` (or the existing registration style) — `config/SessionConfig.java`
- [ ] `LanguageModel` bean only when `apiKey().isPresent()`: `TogetherLanguageModel(restClientBuilder, baseUrl, apiKey, connectTimeout, attemptLimit)`
- [ ] helper `ExecutorService` for model calls (`newVirtualThreadPerTaskExecutor`, `destroyMethod = "shutdownNow"`)
- [ ] `StrategyCatalog` bean: base strategies + (key ? one `ModelStrategy` per offered `LanguageModelName` with a `ThinkingBudget` factory from `ModelProperties` : no-key availability)
- [ ] `docker-compose.yml`: `MODEL_PROVIDER_KEY: ${MODEL_PROVIDER_KEY:-}` on the session service only
- [ ] `SessionConfigTest`: context with no key → catalog has no `model`, no `LanguageModel` bean; with a sentinel key + loopback base URL → `model` present, one strategy per offered model

## Edge cases

| Case | Behaviour |
|---|---|
| no key | no provider client built; context starts; `/strategies` says unavailable |
| key + offered `[a, b]` | two model strategies; each bound to its own name |
| start-up | no provider call (health excludes it) |

## Definition of Done

- [ ] `SessionConfigTest` both contexts pass; `SessionApplicationSmokeTest` still green
- [ ] `docker compose config` shows the variable on the session service only
- [ ] `./gradlew spotlessCheck compileTestJava test` green
