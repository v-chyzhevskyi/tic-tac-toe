---
id: T17
title: "Page SCR-01: model strategy and language model pickers, the no-key unavailable state, and the four new create refusals"
layer: "ui"
deps: []
blocks: ["T18"]
acs: ["AC-01", "AC-03", "AC-13", "AC-14", "AC-19"]
files_hint: ["session-service/src/main/resources/static/index.html", "session-service/src/test/java/com/tictactoe/session/page/PageTestBase.java", "session-service/src/test/java/com/tictactoe/session/page/ScriptedSessionServer.java", "session-service/src/test/java/com/tictactoe/session/page/StartControlsPageTest.java", "session-service/src/test/java/com/tictactoe/session/page/ErrorsPageTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 64 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T17 — Page SCR-01: pickers, no-key state, refusals

## Place in the sequence

- **Blocked by:** — (page tests run against the scripted `HttpServer` and the contract, not the backend) · **Blocks:** T18 — SCR-02 · **Wave:** 1.
- **Lane:** shares `index.html` and the page test fixtures with T18 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** to choose the model strategy for X, for O or for both, and a language model for each such player from the offered list, with the default already selected
> **So that** I can start model against model, or random against model, with one press
>
> — `spec.md §4, US-01, verbatim` · full text: [spec.md](../spec.md)

The Start controls grow a language model picker per model player and an honest "unavailable" state.

## Inlined context

> | default — key configured | `listStrategies` returned `modelStrategy.available = true`. Each `StrategyPicker` lists `strategies` (which now include `model`), preselected as before (X = `rule-based`, O = `random`). **As soon as a player's strategy is `model`**, a second `StrategyPicker` labelled "<P> model:" appears beside it. It lists `modelStrategy.languageModels` in the operator's order, with `defaultLanguageModel` preselected. Switching the strategy away from `model` hides it again and drops its value from the request. Start sends `languageModelX` / `languageModelO` only for model players. |
> | default — no key | `modelStrategy.available = false`. Each `StrategyPicker` lists `strategies` (random, rule-based) plus a **disabled** option "model (unavailable)", using `modelStrategy.id`. A `StatusLine` under the controls reads "Model strategy unavailable: " + `unavailableReason`. There is no language model picker. |
> | starting | everything is disabled, including the language model pickers. On `202` → SCR-02 `empty`. The page already knows each player's strategy and model from the create response |
> | error — language model not offered | `422 session.language_model_not_offered`. `Notice` shows the Problem `detail`. Every language model picker is refilled from `availableLanguageModels`, keeping its value if still offered, else the first entry. Start enabled again |
> | error — language model not allowed | `422 session.language_model_not_allowed`. `Notice` shows the `detail` |
> | error — model unavailable | `422 session.model_unavailable`. `Notice` shows the `detail`; the page reloads the strategies → `default — no key` |
> | error — model-session limit reached | `422 session.model_limit_reached`. `Notice` shows the `detail`. Choices kept, Start enabled again |
> | error — unknown strategy | unchanged; the `availableStrategies` refill now also re-shows `model` when listed |
>
> — `screens.md §SCR-01, states table, abridged` · full text: [screens.md](../screens.md)

> **Component inventory used:** `Board`, `Cell`, `Button`, `StatusLine`, `MoveLog`, `StrategyPicker` (a labelled native `<select>`) and `Notice` (`error` / `info`, `role="alert"`). Language model ids are shown verbatim. Only the system's own wording is shown (AC-16).
>
> — `screens.md §Source + §Rules, abridged` · full text: [screens.md](../screens.md)

> **Hard rule:** one `session-service/src/main/resources/static/index.html` with inline CSS/JS. No build toolchain.
>
> — `CLAUDE.md, Conventions/UI, verbatim`

> **Brownfield gotcha:** test fixtures assume today's catalog (`PageTestBase.CATALOG` is `{"strategies":["random","rule-based"]}`). Mitigation: extend the page fixtures with the model availability and offered list.
>
> — `sad.md §11, brownfield gotcha row 2, abridged` · full text: [sad.md](../sad.md)

Wireframes A1 (key configured, X = model), A2 (no key), C1 (error notice) are in [screens.md](../screens.md).

**Fallback:** insufficient or contradicted by the code → read [screens.md](../screens.md) SCR-01 and [openapi.yaml](../contracts/openapi.yaml) `listStrategies` / `createSession`. Do not guess.

## Data delta

No DB changes.

## API contract

Consumed: `GET /api/v1/strategies` → `{strategies, modelStrategy: {id, available, unavailableReason, languageModels, defaultLanguageModel}}`; `POST /api/v1/sessions` with `languageModelX/O` only for model players → `201 SessionDetails` (incl. `languageModelX/O`) or `422` with `code` ∈ {`session.model_unavailable`, `session.language_model_not_offered` (+ `availableLanguageModels`), `session.language_model_not_allowed`, `session.model_limit_reached`}.

— `contracts/openapi.yaml, listStrategies / createSession, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-01 — happy path (page part: Start with a model player)

> **Given** the operator has set a model provider key and offers a list of language models with one default, and a demo viewer has chosen the model strategy with the default language model for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** a new session starts with those strategies, and the session's details and the page name the language model chosen for X. X's first move is asked of that language model, and the page shows that X is thinking until the move is confirmed
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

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

### AC-14 — domain invariant: model-session limit (page part)

> **When** a demo viewer presses Start with a model player
> **Then** no session is created, and the demo viewer is told that too many games with a language model are running and to try again shortly. A Start without a model player is not affected by this limit (only by the running-session limit, auto-play-game AC-03)
>
> — `spec.md §5, AC-14, abridged (When/Then)` · full text: [spec.md](../spec.md)

### AC-19 — happy path: the operator's offer reaches the page

> **Given** the operator has set a model provider key and an offered list of two language models with one of them as the default, and has started the system
> **When** a demo viewer opens the game page and chooses the model strategy for a player
> **Then** the page offers exactly those two language models, in the operator's order, with the default pre-selected, and a session started with them names the chosen language model in its details
>
> — `spec.md §5, AC-19, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `PageTestBase`: `CATALOG_WITH_KEY` (`test/model-a`, `test/model-b`, default `test/model-b` to prove it's not "first"), `CATALOG_NO_KEY`; `ScriptedSessionServer` can script the four 422 bodies and echo the create body
- [ ] `index.html`: language model `<select>` per player shown iff strategy = `model`; options from `languageModels` in order; default preselected; request includes `languageModelX/O` only for model players
- [ ] no-key: disabled "model (unavailable)" option + `StatusLine` "Model strategy unavailable: No model provider key is configured."
- [ ] four refusal notices per the table (refill / reload behaviour)
- [ ] `StartControlsPageTest`, `ErrorsPageTest`: one test per state row

## Edge cases

| Case | Behaviour |
|---|---|
| switch X from model back to random | picker hidden; `languageModelX` absent from the request |
| default is the second entry | second entry preselected |
| `not_offered` and current value still offered | keep value; otherwise first entry |
| `model_unavailable` | page re-fetches `/strategies` and lands in the no-key state |
| model limit refusal | choices kept; Start enabled |

## Definition of Done

- [ ] page tests pass for every SCR-01 state row (key configured, no key, starting, four new refusals, unknown-strategy refill)
- [ ] no text from a request echo other than contract `detail` / `unavailableReason` is shown
- [ ] existing auto-play-game page tests still green
- [ ] `./gradlew spotlessCheck compileTestJava test` green
