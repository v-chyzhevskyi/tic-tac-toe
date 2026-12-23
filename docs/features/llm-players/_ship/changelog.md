# Changelog — llm-players

## llm-players — a language model can play either side, contained and disclosed move by move

**What:** Besides `random` and `rule-based`, a player can now use the `model` strategy, with a
language model picked from a short list the operator offers. Before each of its moves the session
asks the language model for a cell. Every move in the log, live and after a reload, shows where it
came from:
- `strategy` for a random or rule-based move;
- `model · 2 attempts · 1.8 s` for the model's own cell;
- `fallback · 3 attempts · 10.0 s · no answer in time` for the strategy's own disclosed random move,
  made when the model gave no usable answer in time.

While a model player is choosing, the page shows "#N X is thinking…". If the provider refuses the key,
the credit is exhausted or the model is not available, the session ends as errored and the page names
the reason. Without a key the model strategy shows as unavailable, and everything else works as before.

**Why:** [spec](../spec.md) §1. The pluggable strategy now carries a real outside dependency that is
slow, paid and unreliable, and that dependency is contained in plain sight. The engine is still the
only judge: a model's cell is only a proposed move until the engine confirms it. The decisions that
carry it:
- [ADR-0001](../adr/0001-extend-the-session-service-and-the-game-page-and-leave-the-engine-unchanged.md):
  only the session service and the page change. The engine is untouched.
- [ADR-0002](../adr/0002-widen-the-strategy-port-to-return-a-proposed-move-with-its-origin.md): a
  strategy returns a proposed move together with its origin. The pause before a move is the pace minus
  the thinking time already spent (AC-17).
- [ADR-0003](../adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md):
  each model move has one thinking budget (≤ 3 attempts, ≤ 10 s, ≤ 5 s per attempt). A call still in
  flight when the budget runs out is cut off.
- [ADR-0004](../adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md):
  provider failures are sorted by HTTP status:
  - 429, 500, 503, 504, 524 and 529 (and a timed-out call) are temporary and use up one attempt;
  - 401, 402, 403 and 404 are permanent and end the session as errored;
  - any other status ends the session as an unexpected provider failure.
- [ADR-0005](../adr/0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly.md): the cell is asked
  for as `{"cell": n}` and read strictly. A cell is never guessed out of free text. The model's own
  thinking is turned off (`"reasoning": {"enabled": false}`). Without that, a hybrid thinking model
  such as Qwen3.5 spends its whole answer on reasoning and every move falls back (found against the
  live provider).
- [ADR-0006](../adr/0006-carry-the-move-origin-on-every-confirmed-move-and-derive-the-thinking-state-on-the-page.md):
  every confirmed move carries its origin, in session details and in SSE events. The page works out
  the "thinking" state itself.
- [ADR-0007](../adr/0007-hold-the-key-in-a-redacting-value-type-and-keep-every-test-off-the-real-provider.md):
  the key is held in a value type that redacts itself. No test can reach the real provider.

The spec deliberately narrows two auto-play-game guarantees (spec §1, *Decision override*):
- "no move is made up" now means the session never makes up a move after the engine fails. A fallback
  move is the model strategy's own disclosed choice, made before the engine is asked.
- The 2 s / 15 s timings apply only to sessions without a model player.

**How to use:** see the README section *Model players (optional, paid)*. In short:

```sh
read -rs MODEL_PROVIDER_KEY && export MODEL_PROVIDER_KEY   # Together AI key; never echoed
./run.sh                                                    # open http://localhost:8080/
```

Through the API ([openapi.yaml](../contracts/openapi.yaml), [events.md](../contracts/events.md)):

```sh
curl -s localhost:8080/api/v1/strategies | jq    # model availability + offered language models
id=$(curl -s -XPOST localhost:8080/api/v1/sessions -H 'Content-Type: application/json' \
  -d '{"strategyX":"model","languageModelX":"Qwen/Qwen3.5-9B","strategyO":"random"}' | jq -r .id)
curl -s -XPOST localhost:8080/api/v1/sessions/$id/start
curl -s localhost:8080/api/v1/sessions/$id | jq '.moves[].origin'
# {"kind":"MODEL","attempts":1,"thinkingTimeMs":1800,"fallbackReason":null}
```

**Operational notes:**
- Migration: none. State stays in memory (repo [ADR-0003](../../../adr/0003-in-memory-state.md)).
  New fields (`languageModelX/O`, `moves[].origin`) are added to the session details and to move events.
- Config:
  - `MODEL_PROVIDER_KEY` (environment only, optional). Without it, the model strategy is unavailable.
    Compose passes it to the session service only.
  - `model.offered` / `model.default` (also `MODEL_OFFERED` / `MODEL_DEFAULT`). The defaults are
    `Qwen/Qwen3.5-9B` (default) and `zai-org/GLM-5.3-Flash`. Start-up refuses an empty list or a
    default that is not on it.
  - `model.attempts` (1–3), `model.thinking-time` (1–10 s), `model.attempt-limit` (1–10 s, not above
    the thinking time) and `model.session-limit` (1–5) can only be lowered. Start-up refuses any value
    outside its range.
  - Diagnostics: `LOGGING_LEVEL_COM_TICTACTOE_SESSION_ADAPTERS_OUT_MODEL=DEBUG` logs the provider
    exchange, with the key redacted. Keep it off in normal running (AC-16).
  - Egress: the session service now calls `https://api.together.ai`, and only when a key is set and a
    model player moves.
  - Spend: at most 27 provider calls per game and at most 5 model games at once. Set a spend cap with
    the provider as well.
- Rollback: revert the merge. There is no data to migrate back. Unsetting `MODEL_PROVIDER_KEY` turns
  the feature off without a deploy.

**Acceptance criteria delivered:** AC-01..AC-19, including AC-10b. What they guarantee:
- one-press model against model, and random against model, using offered models only;
- a disclosed origin on every move, live and after a reload;
- strict answers, re-asked within one bounded thinking budget, then a labelled fallback move;
- temporary provider failures use up attempts, and permanent ones end the game naming the provider,
  never the engine;
- the engine still rules on every move;
- spend is capped, and the key never appears in any output;
- the whole behaviour is verifiable with `./gradlew test` without a key.
