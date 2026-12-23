# Epic — llm-players

> **Spec:** [spec.md](../spec.md) · **Design:** [sad.md](../sad.md) · **Data model:** [data-model.md](../data-model.md) · **API:** [openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · **Screens:** [screens.md](../screens.md) · **ADRs:** [adr/](../adr/)

## Goal

A demo viewer can start model against model, or random against model, from one press, and every game still reaches its result unless the provider permanently refuses (spec §2 Goal 1). A hiring reviewer sees each move's origin, attempts and thinking time, live and after a reload (Goal 2). Spend is capped, the key never leaves the operator's configuration, and everything is verifiable without a key (Goal 3).

## Scope

- **In:** `session-service` only — `domain` (origin, budget, reader, port widening), `app` (ModelStrategy, catalog, create validation, loop pacing), `adapters/out/model` (Together client), `adapters/out/memory` (model-session slot), `adapters/in/web` (DTOs, Problems), `config` (ModelProperties, wiring), the page `static/index.html` (SCR-01, SCR-02), the test harness, `system-tests`, CI, README. Surfaces: `[backend-service, web-frontend]`.
- **Out:** `engine-service` (unchanged, ADR-0001); a local or bundled model, a second provider, free-text model names or a key on the page, showing raw model output, tournaments/statistics, checking the key before a game (spec §3).

## Task map

Same DAG as [tasks.json](../tasks.json). Parallel starts: T01, T04, T05, T17.

```mermaid
flowchart LR
    T01["T01 domain: MoveOrigin + error kinds + model per player"]
    T02["T02 app: Strategy port to ProposedMove; choose-then-pause"]
    T03["T03 domain: ThinkingBudget"]
    T04["T04 domain: AnswerReader"]
    T05["T05 wiring: ModelProperties + ApiKey"]
    T06["T06 app: ModelStrategy"]
    T07["T07 infra: TogetherLanguageModel adapter"]
    T08["T08 app: Catalog + create validation"]
    T09["T09 infra: Model-session slot"]
    T10["T10 ports: Origin + models on the wire"]
    T11["T11 ports: Create / strategies API + 422s"]
    T12["T12 wiring: Wire model strategies"]
    T13["T13 tests: Test isolation harness"]
    T14["T14 tests: Slice: provider classes"]
    T15["T15 tests: Slice: limits, pace, shutdown"]
    T16["T16 tests: Slice: key + replay"]
    T17["T17 ui: UI SCR-01 pickers"]
    T18["T18 ui: UI SCR-02 origins + thinking"]
    T19["T19 tests: System test + CI key step"]
    T20["T20 docs: Docs"]
    T01 --> T02
    T01 --> T03
    T02 --> T06
    T03 --> T06
    T04 --> T06
    T05 --> T07
    T06 --> T07
    T01 --> T08
    T02 --> T08
    T05 --> T08
    T01 --> T09
    T05 --> T09
    T01 --> T10
    T08 --> T11
    T09 --> T11
    T06 --> T12
    T07 --> T12
    T08 --> T12
    T09 --> T12
    T05 --> T13
    T10 --> T14
    T12 --> T14
    T13 --> T14
    T11 --> T15
    T12 --> T15
    T13 --> T15
    T10 --> T16
    T11 --> T16
    T12 --> T16
    T13 --> T16
    T17 --> T18
    T10 --> T19
    T12 --> T19
    T13 --> T19
    T12 --> T20
    T18 --> T20```

**Waves** (by longest dependency path): 1 — T01, T04, T05, T17 · 2 — T02, T03, T09, T10, T13, T18 · 3 — T06, T08 · 4 — T07, T11 · 5 — T12 · 6 — T14, T15, T16, T19, T20.

**Serialized lanes** (overlapping `files_hint`): `SimulationRunner.java` T01 → T02 → T08 · `CreateSession.java` T01 → T08 / T09 · `SessionConfig.java` T08 → T12 · `adapters/out/model/` T05 → T07 · `SessionControllerTest.java` T10 / T11 · `index.html` + page fixtures T17 → T18 · `ServiceProcess.java` T13 → T19.

**Compile-coupled changes folded into one task** (tasks step 5): the `Strategy` port widening with both implementers and the loop (T02); the `SessionRepository.create` signature with its implementer and caller (T09); `Session.record` / `Session.create` signature changes with their call sites (T01).

## Tasks

See [tracker.md](./tracker.md) for status. Machine contract: [tasks.json](../tasks.json).

| # | Task | Layer | Blocked by | DoD (short) |
|---|---|---|---|---|
| T01 | Add MoveOrigin to confirmed moves, the five provider/strategy error kinds, and a language model per player to Session | domain | — | MoveOriginTest … |
| T02 | Widen the Strategy port to return a ProposedMove, and make the loop choose, then pause the remainder of the pace | app | T01 | SimulationRunnerTest shows origin STRATEGY recorded … |
| T03 | Implement ThinkingBudget: one deadline, attempts, per-attempt wait and the fallback-reason rule | domain | T01 | ThinkingBudgetTest with MutableClock passes for attempts and deadline exhaustion … |
| T04 | Implement the strict AnswerReader: {"cell": 1..9} naming an empty cell, or an unusable reason | domain | — | AnswerReaderTest passes one case per AC-06 shape: trimmed {"cell": n} on an empty cell is usable … |
| T05 | Add ModelProperties with a redacting ApiKey, validated bounds and the model.* block in application.yml | wiring | — | ModelPropertiesTest passes every bound and consistency rule … |
| T06 | Implement ModelStrategy behind a LanguageModel port: attempt on a helper thread, retry with the reason, fallback, or StrategyFailure | app | T02, T03, T04 | ModelStrategyTest with a fake LanguageModel and MutableClock passes for retry-with-reason … |
| T07 | Implement TogetherLanguageModel: strict-schema chat request, explicit timeouts, and status classification per ADR-0004 | infra | T05, T06 | TogetherLanguageModelTest against WireMock maps every ADR-0004 status row … |
| T08 | Inject strategies into StrategyCatalog with model availability, and validate language models and the no-key rule in CreateSession | app | T01, T02, T05 | StrategyCatalogTest and CreateSessionTest pass for the no-key refusal … |
| T09 | Reserve and release the model-session slot atomically with the running-session slot | infra | T01, T05 | InMemorySessionRepositoryTest passes for the 6th model create refused … |
| T10 | Put the move origin, each player's language model and startedAt/endedAt on the move event and session details | ports | T01 | Controller tests assert the exact JSON of STRATEGY … |
| T11 | Accept language models on create, return model availability from /strategies, and map the four new 422 Problems | ports | T08, T09 | SessionControllerTest asserts both /strategies shapes and the exact Problem body of each of the four new 422s … |
| T12 | Wire the provider client and one ModelStrategy per offered model into the catalog, only when a key is set; pass the key to compose | wiring | T06, T07, T08, T09 | SessionConfigTest shows no provider client and no model strategy without a key … |
| T13 | Keep every test off the real provider: stub provider in slice support, explicit model.* properties, loopback guard, blocked host, stripped env | tests | T05 | A guard test fails a non-loopback model.base-url and shows api.together.ai resolving to the unroutable address … |
| T14 | Slice-test every provider class end to end: retries, fallbacks, errored reasons, the 27-call worst case and an engine refusal of a model move | tests | T10, T12, T13 | One slice test per ADR-0004 row passes end to end … |
| T15 | Slice-test the model-session limit, the pace with thinking time, Start responsiveness, shutdown mid-thought and unaffected non-model games | tests | T11, T12, T13 | Slice tests pass for the 6th model Start refused (also concurrently) … |
| T16 | Slice-test the sentinel-key search over every output, offered-only provider requests, and identical origins on replay | tests | T10, T11, T12, T13 | The sentinel-key slice test finds no 4-character run of the key and no provider marker text in logs … |
| T17 | Page SCR-01: model strategy and language model pickers, the no-key unavailable state, and the four new create refusals | ui | — | Page tests pass for every SCR-01 state: language model picker per model player in operator order with the default preselected … |
| T18 | Page SCR-02: OriginTag on every row, the derived thinking row, the Players line, details-on-follow and the provider errored notices | ui | T17 | Page tests pass for every SCR-02 state: OriginTag per kind on live and replayed rows … |
| T19 | System-test a model-against-model game on both real jars against a loopback stub provider, and run the suite in CI with a dummy key set | tests | T10, T12, T13 | ModelGameSystemTest plays model against model on both real jars against a loopback stub to a finished game with each player asked only of its own model … |
| T20 | Document the model strategy for operators and reviewers: README, architecture-map §Frontend OriginTag, glossary flags | docs | T12, T18 | README documents the key variable … |
## Risks / Hard rules

- **Engine untouched** (ADR-0001): no task edits `engine-service/`. A model's cell is a proposed move the engine rules on (AC-11).
- **No shared code, light hexagonal** (project ADR-0002): `domain` imports nothing from Spring or `app`; `AdaptersLayeringTest` must stay green in every task. T04 must not pull Jackson into `domain` if the layering rule forbids it.
- **No `instanceof` on a strategy kind in the loop** (sad §4, choice 2).
- **The key** lives only in `ApiKey`, only from `MODEL_PROVIDER_KEY`, only in the `Authorization` header; never in a log, event, detail, Problem or the page — not even 4 consecutive characters (ADR-0007, spec §6). No HTTP wire logging for the provider client; Actuator exposes only `health`.
- **Provider text never passes through:** the error body is never read, the raw answer never leaves `AnswerReader` (ADR-0004, ADR-0005, AC-16).
- **Status rule:** business-rule refusals 422, state conflicts 409, malformed 400 (the user's API status rule, sad §2).
- **Tests never reach the real provider** (AC-18): every test context sets `model.*` explicitly; T13 lands before any test that runs a model game.
- **Caps are hard:** ≤ 3 attempts, ≤ 10 s, ≤ 5 model sessions, ≤ 27 calls per game; the operator may only lower them (spec §6).
- **Effort vs deadline:** the breakdown sums to ~16 person-days (8 S ≈ 0.5 d, 12 M ≈ 1 d) against the "about one week" working assumption (sad §11, open question carried from auto-play-game). Cut order if time runs short: T20 polish, then the non-critical T15 timing rows; never T13, T14, T16.
- **Upstream flags carried, not decided here:** `screens.md` flags a Flow 5 sequence gap (the page fetches session details on follow — T18 builds it per `screens.md`); sad §6 flags that ADR-0003 does not say which wins when shutdown and the deadline coincide — T06 and T15 implement and test "the interrupt wins", as spec §6 Shutdown requires.
