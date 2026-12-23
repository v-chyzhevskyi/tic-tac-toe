---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: M
---

# API sync report — llm-players

**Inputs read:**
- `data-model.md` (present; commit `a3e1d0f`);
- `sad.md` §6 (6 flows), with `target_surfaces: [backend-service, web-frontend]`;
- `spec.md` §4/§5 (US-01..10, AC-01..19, AC-10b);
- ADR-0001..0007;
- `ux-flows.md` (SCR-01, SCR-02);
- the auto-play-game contract, `events.md` and data model;
- the live `session-service` DTOs and `ProblemDetailsAdvice`;
- the repo's API status rule (422 business rule / 409 state conflict / 400 malformed).

**Size/route:** M / standard (from `.size` / `.route`).
**Interface kind:** HTTP/REST from `target_surfaces` (`backend-service`), so the output is `openapi.yaml`. The stream payloads change, so `events.md` is written too. The `web-frontend` surface (the game page) consumes this contract.
**Scope:** session-service only. engine-service is unchanged (ADR-0001) and stays in `../../auto-play-game/contracts/openapi.yaml`.
**Lint:** `spectral` is not installed, so it was not run. A local check passed:
- the YAML parses, and every `$ref` resolves;
- all 29 JSON examples (requests, responses, SSE `data:` lines) validate against their schemas (JSON Schema 2020-12);
- four bad `MoveOrigin` combinations are rejected by the schema.

Suggested: `npx @stoplight/spectral-cli lint docs/features/llm-players/contracts/openapi.yaml` (the repo has no OpenAPI tooling wired, as in auto-play-game).

## Decisions taken at this stage (review these)

| # | Decision | Resolution and why |
|---|---|---|
| D-1 | Model strategy wire id | `model` (closes data-model TBD). Short, and parallel to `random` / `rule-based` |
| D-2 | Strategies response shape | **Additive:** `strategies` stays the array of names a create may use right now (it gains `model` only with a key). A new `modelStrategy` object adds `{id, available, unavailableReason, languageModels, defaultLanguageModel}` (AC-13, AC-19, ADR-0006). `id` lets the page show `model` as unavailable without hard-coding the name. Without a key, `languageModels` and `defaultLanguageModel` are `null` ("offers no language model list") |
| D-3 | Language model in create | Optional `languageModelX` / `languageModelO`. Free strings, so that a value outside the offered list is a 422 with the list, not a 400 (AC-03). Omitted equals null |
| D-4 | New refusals (all **422**, per the status rule) | `session.model_unavailable` (no key, AC-13), `session.language_model_not_offered` (missing or unknown, with `availableLanguageModels`, AC-03/AC-15), `session.language_model_not_allowed` (named for a non-model player, AC-03), `session.model_limit_reached` (AC-14). Two refusals rather than one for AC-03, because the spec gives the two cases different messages |
| D-5 | Create check order | 400 → model without key → unknown strategy → language model not offered (X, then O) → not allowed (X, then O) → running limit → model limit. "Model without key" comes before "unknown strategy" because without a key `model` is not in the catalog, and AC-13 needs its own reason (data-model choice 6). The running limit comes before the model limit (data-model choice 5) |
| D-6 | Move origin on the wire | A nested `origin` object `{kind, attempts, thinkingTimeMs, fallbackReason}` on every `ConfirmedMove` and `MoveEvent`. Enum values in UPPER_SNAKE like `SessionError.kind`. The page maps them to its plain words. Thinking time is integer milliseconds (closes data-model TBD). Every field is always present (null where not applicable), as elsewhere in this API |
| D-7 | `startedAt` / `endedAt` in details | **Added** (nullable date-time), closing the data-model TBD. SAD §10 R-1 reads game durations from them. They are already stored, so this adds no new state |
| D-8 | `info.version` | `0.2.0` (auto-play-game is `0.1.0`). Every change is additive. **The owner confirms it with a CHANGELOG line**, because this skill does not bump versions silently |

**Deviations from the skill defaults (inherited, unchanged):**
- Problem Details + `code`, not `{code, message, details?}`;
- no `BearerAuth`, with global `security: []` (and the key is never a request field);
- no `Idempotency-Key`: `createSession` stays deliberately non-idempotent, and no flow retries a mutating call to this API;
- no pagination, because nothing is listed;
- camelCase fields.

**Out of scope on purpose:** the outbound Together AI call (the request and response records of `TogetherLanguageModel`). It is a provider's API that we consume, not one we expose. ADR-0004 (status table) and ADR-0005 (`{"cell": 1..9}` schema) pin it, and the WireMock stubs test it.

## A. Field origins

| schema_path | origin | confidence |
|---|---|---|
| listStrategies.strategies[] | data-model → `StrategyName` (catalog keys; `model` iff key) | high |
| listStrategies.modelStrategy.id | data-model → `StrategyName` `model` (D-1) | high |
| listStrategies.modelStrategy.available | data-model → catalog "knows model availability" (SAD §5), `ModelProperties.api-key` present | high |
| listStrategies.modelStrategy.unavailableReason | spec AC-13 reason text, SAD §8 Error handling | medium |
| listStrategies.modelStrategy.languageModels[] | data-model → `LanguageModelName`; `ModelProperties.offered` (ordered, unique, SAD §2/§8) | high |
| listStrategies.modelStrategy.defaultLanguageModel | data-model → `ModelProperties.default` (∈ offered, SAD §2) | high |
| createSession.strategyX / strategyO | data-model → `Session.strategyX/O` | high |
| createSession.languageModelX / languageModelO | data-model → `Session.languageModelX/O` (iff model) | high |
| SessionDetails.languageModelX / languageModelO | data-model → `Session.languageModelX/O` | high |
| SessionDetails.startedAt / endedAt | data-model → `Session.startedAt/endedAt` (stored since auto-play-game; D-7) | high |
| SessionDetails.moves[].origin | data-model → `ConfirmedMove.origin` | high |
| MoveOrigin.kind | data-model → `MoveOrigin.kind` (STRATEGY / MODEL / FALLBACK) | high |
| MoveOrigin.attempts | data-model → `MoveOrigin.attempts` (null iff STRATEGY, else 1..3) | high |
| MoveOrigin.thinkingTimeMs | data-model → `MoveOrigin.thinkingTime` (`Duration`, ms, 0..10 s) → integer ms (D-6) | high |
| MoveOrigin.fallbackReason | data-model → `FallbackReason` (iff FALLBACK) | high |
| SessionError.kind (5 new values) | data-model → `ErrorReason.Kind` additions | high |
| SessionError.message (new kinds) | data-model → `ErrorReason` fixed messages | high |
| SessionError.rule | data-model → null for every new kind | high |
| MoveEvent.origin | data-model → `ConfirmedMove.origin`; ADR-0006 | high |
| ErroredEvent | data-model → `ErrorReason` | high |
| Problem.code (4 new values) | derived (`module.error_name`), SAD §8 Error handling | medium |
| Problem.availableLanguageModels | spec AC-03 ("told which language models are offered") + `ModelProperties.offered` | medium |
| Problem.detail (new refusals) | spec AC-03 / AC-13 / AC-14 wording | medium |
| *all other fields* | unchanged from auto-play-game, whose report holds their origins | high |

There are no `low` rows. Every new field traces to `data-model.md`, and every new message to a spec AC.

## B. Drift findings (4-point checklist)

1. **Endpoint ↔ data-model** *(core)* ✓. Every operation reads or writes `Session`:
   - `listStrategies` reads the catalog and the model availability (configuration that `data-model.md` names as not stored);
   - `createSession` writes `Session` with its language models and reserves the `Slots`;
   - `getSession` and `streamSessionEvents` read `Session`, `ConfirmedMove` and `MoveOrigin`;
   - `startSimulation` is unchanged.
2. **Error code ↔ repo error definition** *(core)* ✓, with the new codes proposed here. The repo defines its codes in `ProblemDetailsAdvice` (one handler per typed exception). All six existing codes match it. The four new codes map one-to-one to typed exceptions that `data-model.md` and SAD §5 already name: `ModelUnavailableException`, `LanguageModelNotOfferedException`, `LanguageModelNotAllowedException`, and a model-session limit exception (named `ModelSessionLimitReachedException` here). They are to be added to `ProblemDetailsAdvice` at `implement`.
3. **Validation ↔ constraint** *(core)* ✓.
   - `attempts` 1..3, `thinkingTimeMs` 0..10000, `seq` 1..9, the origin invariants (a `oneOf` per `kind`), and the iff-null rules all match the `data-model.md` compact-constructor rules.
   - `LanguageModelName` is `minLength: 1` with no pattern, matching "not blank, verbatim, case-sensitive".
   - Membership in the offered list is a business rule (422), not a schema bound, the same as for strategies.
   - The configured, possibly lower caps are enforced at runtime, not in the schema (data-model: "hard cap in the record, configured cap in `ThinkingBudget`").
4. **OpenAPI ↔ sequence** *(supporting)* ✓, with one follow-up note:
   - Flow 1 `alt` branches → `listStrategies` `withKey` / `noKey`; `createSession` 422 `languageModelNotOffered` / `languageModelNotAllowed` / `modelUnavailable` / `limitReached` / `modelLimitReached`; 201.
   - Flow 2 → `MoveEvent.origin` (model / fallback reasons). Flow 3 → `errored` with the new kinds, and the engine kinds unchanged for AC-11.
   - Flow 4 → create with two language models, the loop of `move` events, and `finished` / `errored`. Flow 5 → replay and details with origins.
   - The shutdown flow has no API surface.
   - *Note:* Flow 1 draws one refusal, "the offered language models listed", for both "not offered / missing" and "named for a non-model player". The contract splits them (D-4), because AC-03 gives the second case its own message. Flow 1 also lists the two limits in one branch, and the contract gives them separate codes. Both splits are refinements, not contradictions. If wanted, `sequences` can redraw Flow 1 with the split. Nothing blocks.

**Flags this run:** 0 core, 1 supporting note. The run was not paused.

## C. Back-feed — coverage cross-check

| AC | Contract element |
|---|---|
| AC-01 | `createSession` 201 (`languageModelX` named), `startSimulation` 202 |
| AC-02 | `createSession` `modelAgainstModel`, details with both language models, `finished` |
| AC-03 | 422 `session.language_model_not_offered` (+ list), 422 `session.language_model_not_allowed` |
| AC-04 | `MoveOrigin` on `MoveEvent` and `ConfirmedMove` |
| AC-05, AC-06, AC-07, AC-08 | `MoveOrigin` `MODEL` (attempts) / `FALLBACK` (reason). The behaviour is internal, and its outcome is observable only through the origin |
| AC-09 | `SessionError.kind` `PROVIDER_KEY_REFUSED` / `PROVIDER_CREDIT_EXHAUSTED` / `PROVIDER_MODEL_UNAVAILABLE` |
| AC-10 | the provider kinds are distinct from the engine kinds; `STRATEGY_FAILED` |
| AC-10b | `PROVIDER_FAILED`, `STRATEGY_FAILED` |
| AC-11 | `SessionError` engine kinds unchanged |
| AC-12 | `getSession` moves with `origin`; replayed `move` events (`events.md`) |
| AC-13 | `listStrategies` `noKey`; 422 `session.model_unavailable` |
| AC-14 | 422 `session.model_limit_reached` |
| AC-15 | 422 `session.language_model_not_offered` before any provider call; no field lets a request name an unoffered model or carry a key |
| AC-16 | every `detail` / `message` / `unavailableReason` is fixed wording; no field carries a key, raw answer or provider text |
| AC-17 | `thinkingTimeMs`; the pacing itself has no API surface (a slice test pins it) |
| AC-18 | N/A: a test-run property |
| AC-19 | `listStrategies.modelStrategy.languageModels` (operator's order) + `defaultLanguageModel` |

- **Every operation → user story:**
  - `listStrategies`: US-01, US-05, US-10;
  - `createSession`: US-01, US-05, US-06;
  - `getSession`: US-02, US-04, US-07, US-08;
  - `startSimulation`: US-01;
  - `streamSessionEvents`: US-02, US-03, US-04.
- **Sequence gaps (responses needed but drawn in no §6 flow):** none. The 400 and 404 responses are inherited from auto-play-game, where they were accepted as transport-level (its D-3).
- **Open questions saved:** none.

## Follow-ups for later stages

- `implement`: four exception handlers in `ProblemDetailsAdvice`. The new fields go on `StrategyCatalogDto`, `CreateSessionRequest`, `SessionDetailsDto`, `ConfirmedMoveDto` and `MoveEventDto`. `PageTestBase.CATALOG` must follow the new `StrategyCatalog` shape (SAD §11 brownfield gotcha).
- `screens` / page: map `MoveOrigin.kind` and `fallbackReason` to the spec's plain words. Show `modelStrategy.unavailableReason` as-is.
- Owner: confirm `info.version` 0.2.0 with a CHANGELOG line (D-8).
