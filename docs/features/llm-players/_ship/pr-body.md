## Summary

Adds a third strategy, `model`. The session asks a language model from the operator's offered list
for a cell before each move. The model is bounded by one thinking budget per move and read strictly.
When the budget runs out, a disclosed random fallback move is played. Every confirmed move now
carries its origin (`strategy` / `model` / `fallback`, with attempts and thinking time), live and
after a reload. A permanent provider refusal ends the session and names the provider. Without a key,
nothing changes. The engine is untouched and still the only judge. See the
[spec](docs/features/llm-players/spec.md) and the
[changelog](docs/features/llm-players/_ship/changelog.md).

**Stacked on `feature/auto-play-game`**: this branch contains its 59 commits. Merge that one first, or
review only the 74 commits from `cf45f92` onwards.

## Acceptance criteria

- AC-01: model against random from one press. The details and the page name the language model, and the page shows "thinking" ✓
- AC-02: model against model. Each player is asked only of its own language model ✓
- AC-03: an unoffered, missing or misplaced language model is refused with the offered list ✓
- AC-04: every move shows its origin, attempts, thinking time and fallback reason ✓
- AC-05: an unusable answer is asked again with the reason. The engine never sees it ✓
- AC-06: only a strict `{"cell": n}` counts. A cell is never guessed out of free text ✓
- AC-07: thinking budget of ≤ 3 attempts and ≤ 10 s, then a fallback move at once. A late answer is ignored ✓
- AC-08: a temporary provider failure uses up one attempt and is retried at once ✓
- AC-09: a refused key, exhausted credit or an unavailable model ends the session as errored, with no fallback ✓
- AC-10: provider failures name the provider, never the engine ✓
- AC-10b: an unexpected provider status or a model-strategy fault ends the session with the system's own wording ✓
- AC-11: the engine rules on model moves exactly as on any other ✓
- AC-12: origins survive a reload. A retried confirmation shows its origin once ✓
- AC-13: no key means the model strategy is unavailable, with the reason. Everything else plays as before ✓
- AC-14: model-session limit of 5. The operator may only lower it ✓
- AC-15: only offered language models ever reach the provider ✓
- AC-16: the key and provider text appear in no log, event, detail or page ✓
- AC-17: the pause before a move is the pace minus the thinking time already spent ✓
- AC-18: the suite never contacts the real provider and gives the same results with or without a key ✓
- AC-19: the operator's offer reaches the page in order, with the default pre-selected ✓

## Design

- Spec: `docs/features/llm-players/spec.md`
- Architecture: `docs/features/llm-players/sad.md`
- Decisions: `docs/features/llm-players/adr/` (ADR-0001..0007)
- Data model: `docs/features/llm-players/data-model.md` (no migrations, in-memory)
- API: `docs/features/llm-players/contracts/openapi.yaml`, `contracts/events.md`
- Screens / flows: `screens.md`, `ux-flows.md`. Test plan: `test-plan.md`
- Review: `docs/features/llm-players/_review/` (rounds 1–4 CHANGES REQUESTED, round 5 **PASS**)

## Tasks (SDD-Task trailers)

| Task | Commit | |
|---|---|---|
| T01 | 7f31d6f | move origin, provider error kinds and a language model per player |
| T04 | e32894a | strict AnswerReader for a model's cell |
| T05 | 814d86e | ModelProperties with a redacting ApiKey |
| T02 | 4da380d | strategies propose a move with its origin; choose, then pause |
| T03 | 8bf8d29 | ThinkingBudget for one model move |
| T09 | 46b1efa | reserve the model-session slot with the running slot |
| T10 | 5e9840a | move origin and language models on the wire |
| T13 | 7825a3b | keep every test off the real model provider |
| T06 | 02d3605 | ModelStrategy behind a LanguageModel port |
| T08 | fa5f3ca | catalog knows model availability; create validates models |
| T07 | 1b1e2f0 | TogetherLanguageModel classifies provider calls by status |
| T11 | 9c81c9f | strategies and create speak model availability and four 422s |
| T12 | 001bdd6 | wire the provider client and one model strategy per model |
| T14 | 522e904 | model games end to end against the stub provider |
| T15 | 7b56eaa, 947ab6c | model limit, pace and shutdown slices; stop simulations on close only |
| T16 | 336e97f | key confidentiality, offered-only models and origin replay |
| T17 | 23bec99 | the page picks a language model for each model player |
| T18 | 34d1199 | the live view shows each move's origin and who is thinking |
| T19 | a1b48a5 | a model game across both real services; CI reruns with a key set |
| T20 | 09e67a6 | model players in the README; OriginTag in the architecture map |
| T21–T30 | d127889 … 5182969 | review round 1 follow-ups (engine-after-model, origin on every move, shutdown, logs, 64 KiB body cap) |
| T31–T36 | 6f1d222 … 78fabe4 | review round 2 follow-ups (body-cap boundary, cut-call outcome, prompt hygiene, SCR-02 refusals) |
| T37–T40 | 7fd2aed … eec5247 | review rounds 3–4 follow-ups (no-pace outcome slices keep the suite ≤ 3 min; docs) |
| ship | cdbe749 | WARN on attempts that use up budget; provider exchange at DEBUG, key redacted (opt-in) |
| ship | 461f094 | turn the model's thinking off (`reasoning.enabled=false`), so it answers with the cell |

## Verification

- Gate (`./gradlew spotlessCheck compileTestJava test --rerun-tasks`, fresh on `fbf0307`, re-run green
  on `461f094`): **582 tests,
  0 failures**, 2 min 50 s wall. 159.6 s of test time, under the spec §6 limit of 3 min:
  - session-service: 132.4 s
  - system-tests: 24.8 s
  - engine-service: 2.3 s
- Tiers: unit, service slice (WireMock engine plus a loopback stub provider), page component
  (Playwright), and system (both real jars, including a model-against-model game). CI runs the suite
  a second time with a dummy `MODEL_PROVIDER_KEY` (AC-18).
- **Ran the feature.** Both real bootJars ran on spare ports: first with no key, then with a dummy
  sentinel key and `--model.base-url` pointed at a local stub of the chat-completions endpoint.
  - **AC-13**: with no key, `GET /strategies` returns `available:false`, "No model provider key is
    configured.". A model create returns 422 `session.model_unavailable`. A rule-based against random
    game played to FINISHED / WON X.
  - **AC-04**: in that game, every move's origin is `STRATEGY`.
  - **AC-03**: with a key:
    - an unoffered model (`openai/gpt-x`) or a missing model returns 422 `language_model_not_offered`
      with the offered list;
    - a model named for a random player returns 422 `language_model_not_allowed`.
  - **AC-14**: with `model.session-limit=2`, the 3rd create with a model player returns 422
    `model_limit_reached`. A random-only create still returns 201.
  - **AC-05 / AC-06**: the stub answered "Sure! I'll take the centre, cell 5." first, and
    `{"cell": n}` only to the retry that carried the unusable reason. Every model move showed
    `MODEL · attempts 2`, and the game ended FINISHED / WON X. Stub log: 4 first asks and 4 retries
    for 4 moves.
  - **AC-02 / AC-09 / AC-10**: in model (Qwen) against model (GLM, where the stub answers 401):
    - X's move 1 came from Qwen;
    - O's first ask went to GLM, once only;
    - the session went to `ERRORED` with `PROVIDER_KEY_REFUSED` "The model provider refused the
      key." over SSE, with no fallback, and the board stayed at move 1.
  - **AC-08**: an earlier version of my stub crashed on chunked request bodies. Each dropped
    connection used up one attempt. After 3 attempts the move fell back with reason
    `PROVIDER_TEMPORARILY_UNAVAILABLE`, and the game still finished.
  - **AC-15**: the stub saw only `Qwen/Qwen3.5-9B` and `zai-org/GLM-5.3-Flash`.
  - **AC-16**: I searched the session and engine logs, the catalog and the page for every 4-character
    run of the sentinel key. The only hits were two from the plain word "sentinel" in my own test key
    ("Authenticator", "is sent only"). Its random part and its prefix appear nowhere. The stub's 401
    body text never appeared.
- **Against the live Together AI provider (owner's run):**
  - The first run showed every model move falling back. DEBUG showed why: `Qwen/Qwen3.5-9B` thinks by
    default, wrote "Thinking Process: …" into `content` and hit `finish_reason: length` at 64 tokens,
    so no answer named a cell.
  - Fixed in `461f094`: every request now sends `"reasoning": {"enabled": false}` (ADR-0005
    amendment). Live after the fix: `{"cell": 9}`, `finish_reason: stop`, 7 tokens, 180 ms, and moves
    with origin `MODEL`.
  - Diagnosing this added opt-in DEBUG logging of the provider exchange, with the key redacted
    (`cdbe749`). Logs at the default level are unchanged (AC-16).
- **Not run here:** the spec §7 KPI "≥ 80 % model moves in 10 owner-run games" (the owner's
  pre-submission run), and `zai-org/GLM-5.3-Flash` against the live provider with the new field.
  `docker compose up` runs in CI only.

## Operational notes

- Migration: none. State is in memory.
- Config:
  - optional `MODEL_PROVIDER_KEY` (environment only, passed to the session service only);
  - `model.offered` / `model.default`;
  - limits that can only be lowered: `model.attempts`, `model.thinking-time`, `model.attempt-limit`,
    `model.session-limit`. Start-up refuses any value outside its range.
- New egress to `https://api.together.ai`, only when a key is set. Set a spend cap with the provider
  (at most 27 calls per game, at most 5 model games at once).
- Rollback: revert the merge, or unset `MODEL_PROVIDER_KEY` to turn the strategy off without a deploy.

🤖 Generated with [Claude Code](https://claude.com/claude-code)
