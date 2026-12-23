# Tracker — llm-players

> Status of every task in the epic. `implement` updates `done` as it commits each task.
> States: `todo` · `in_progress` · `blocked` · `review` · `done`.

| # | Task | Layer | Owner | Estimate | Blocked by | Status |
|---|---|---|---|---|---|---|
| T01 | [Add MoveOrigin to confirmed moves, the five provider/strategy error kinds, and a language model per player to Session](T01-move-origin-error-kinds-and-language-models.md) | domain | candidate (take-home author) | M | — | done |
| T02 | [Widen the Strategy port to return a ProposedMove, and make the loop choose, then pause the remainder of the pace](T02-widen-strategy-port-and-choose-then-pause.md) | app | candidate (take-home author) | M | T01 | done |
| T03 | [Implement ThinkingBudget: one deadline, attempts, per-attempt wait and the fallback-reason rule](T03-thinking-budget.md) | domain | candidate (take-home author) | S | T01 | done |
| T04 | [Implement the strict AnswerReader: {"cell": 1..9} naming an empty cell, or an unusable reason](T04-answer-reader.md) | domain | candidate (take-home author) | S | — | done |
| T05 | [Add ModelProperties with a redacting ApiKey, validated bounds and the model.* block in application.yml](T05-model-properties-and-api-key.md) | wiring | candidate (take-home author) | S | — | done |
| T06 | [Implement ModelStrategy behind a LanguageModel port: attempt on a helper thread, retry with the reason, fallback, or StrategyFailure](T06-model-strategy.md) | app | candidate (take-home author) | M | T02, T03, T04 | done |
| T07 | [Implement TogetherLanguageModel: strict-schema chat request, explicit timeouts, and status classification per ADR-0004](T07-together-language-model-adapter.md) | infra | candidate (take-home author) | M | T05, T06 | done |
| T08 | [Inject strategies into StrategyCatalog with model availability, and validate language models and the no-key rule in CreateSession](T08-catalog-and-create-validation.md) | app | candidate (take-home author) | M | T01, T02, T05 | done |
| T09 | [Reserve and release the model-session slot atomically with the running-session slot](T09-model-session-slot.md) | infra | candidate (take-home author) | S | T01, T05 | done |
| T10 | [Put the move origin, each player's language model and startedAt/endedAt on the move event and session details](T10-origin-and-models-on-the-wire.md) | ports | candidate (take-home author) | S | T01 | done |
| T11 | [Accept language models on create, return model availability from /strategies, and map the four new 422 Problems](T11-create-catalog-and-problems-api.md) | ports | candidate (take-home author) | M | T08, T09 | done |
| T12 | [Wire the provider client and one ModelStrategy per offered model into the catalog, only when a key is set; pass the key to compose](T12-wire-model-strategies.md) | wiring | candidate (take-home author) | S | T06, T07, T08, T09 | done |
| T13 | [Keep every test off the real provider: stub provider in slice support, explicit model.* properties, loopback guard, blocked host, stripped env](T13-test-isolation-harness.md) | tests | candidate (take-home author) | M | T05 | done |
| T14 | [Slice-test every provider class end to end: retries, fallbacks, errored reasons, the 27-call worst case and an engine refusal of a model move](T14-slice-provider-failures-and-fallbacks.md) | tests | candidate (take-home author) | M | T10, T12, T13 | done |
| T15 | [Slice-test the model-session limit, the pace with thinking time, Start responsiveness, shutdown mid-thought and unaffected non-model games](T15-slice-limits-pace-and-shutdown.md) | tests | candidate (take-home author) | M | T11, T12, T13 | done |
| T16 | [Slice-test the sentinel-key search over every output, offered-only provider requests, and identical origins on replay](T16-slice-key-confidentiality-and-replay.md) | tests | candidate (take-home author) | M | T10, T11, T12, T13 | done |
| T17 | [Page SCR-01: model strategy and language model pickers, the no-key unavailable state, and the four new create refusals](T17-ui-start-controls-model-pickers.md) | ui | candidate (take-home author) | M | — | done |
| T18 | [Page SCR-02: OriginTag on every row, the derived thinking row, the Players line, details-on-follow and the provider errored notices](T18-ui-live-view-origins-and-thinking.md) | ui | candidate (take-home author) | M | T17 | done |
| T19 | [System-test a model-against-model game on both real jars against a loopback stub provider, and run the suite in CI with a dummy key set](T19-system-test-and-ci-key-step.md) | tests | candidate (take-home author) | S | T10, T12, T13 | done |
| T20 | [Document the model strategy for operators and reviewers: README, architecture-map §Frontend OriginTag, glossary flags](T20-docs-readme-and-map.md) | docs | candidate (take-home author) | S | T12, T18 | done |
| T21 | Slice-test an engine unreachable beyond the retry budget right after a model move (review S1-1) | tests | candidate (take-home author) | S | T14 | done |
| T22 | Assert origin STRATEGY on every random and rule-based move on the wire (review S1-2) | tests | candidate (take-home author) | S | T14, T15 | done |
| T23 | System test: the session's and the engine's boards agree after a model game (review S1-3) | tests | candidate (take-home author) | S | T19 | done |
| T24 | Page test: a model refusal while following a session leaves SCR-02 unchanged (review S1-4) | ui | candidate (take-home author) | S | T17, T18 | done |
| T25 | Slice-test the worst-case game duration at the worst-case delay (review S1-5) | tests | candidate (take-home author) | S | T14 | done |
| T26 | An interrupt wins over a rejected provider call at shutdown (review S2-2) | app | candidate (take-home author) | S | T06 | done |
| T27 | Stop all executors within one shared shutdown deadline and name the one that hangs (review S2-3) | wiring | candidate (take-home author) | S | T15 | done |
| T28 | Provider-call logs carry sessionId/gameId and a cut call is not logged as NO_CONNECTION (review S2-1) | infra | candidate (take-home author) | S | T06, T07 | done |
| T29 | Cap the provider's 200 body and treat an oversized body as Unexpected (review S2-4) | infra | candidate (take-home author) | S | T07 | done |
| T30 | One uniform-random-cell rule: ModelStrategy's fallback uses RandomStrategy.pick (review S2-5) | app | candidate (take-home author) | S | T06 | done |
| T31 | Page test: an AC-03 language model refusal while following a session leaves SCR-02 unchanged (re-review R1) | ui | candidate (take-home author) | S | T24 | done |
| T32 | Make test-plan rows L1, L2, L3 and Prompt content describe the real tests; assert the prompt carries no session id, game id or key (re-review R2) | tests | candidate (take-home author) | S | T15, T16 | done |
| T33 | Bring the worst-case-duration slice test under ~10 s with 1 s budgets so the suite stays within 3 min (re-review R3) | tests | candidate (take-home author) | S | T25 | done |
| T34 | Pin the provider-body cap at exactly 65 536 vs 65 537 bytes (re-review N1) | infra | candidate (take-home author) | S | T29 | done |
| T35 | The cut-call test asserts the returned Temporary(TIMED_OUT), not only the absent WARN (re-review N2) | infra | candidate (take-home author) | S | T28 | done |
| T36 | A model_unavailable refusal while following leaves SCR-02 status as it was (re-review N3) | ui | candidate (take-home author) | S | T24 | done |
| T37 | Bring the full gate back within the spec §6 3-minute suite budget: outage-free model slices skip the pace via NoPaceConfig (re-review R3-1) | tests | candidate (take-home author) | S | T33 | done |
| T38 | Fix two test-plan wording slips from T32: "e2e and e2e" and the L2 "random-only create" (re-review R3-2, R3-3) | tests | candidate (take-home author) | S | T32 | done |
| T39 | Record T37's no-pace approach in the artifacts and why EngineFailureSliceTest keeps the real pacer (re-review R4-1) | tests | candidate (take-home author) | S | T37 | done |
| T40 | Fix two wording slips from T39: the T39 dod's headroom figure and NoPaceConfig's pace count (re-review R5-1, R5-2) | tests | candidate (take-home author) | S | T39 | done |

**Total:** 40 tasks (T21–T30: review follow-ups from `_review/review-2026-12-23.md`; T31–T36: from `_review/review-2026-12-23-r2.md`; T37–T38: from `_review/review-2026-12-23-r3.md`; T39: from `_review/review-2026-12-23-r4.md`; T40: from `_review/review-2026-12-23-r5.md`), ~25 person-days (S ≈ 0.5 d, M ≈ 1 d).
