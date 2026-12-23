---
status: draft            # draft | approved
feature_size: "M"
tool: "code"
updated_at: "2026-12-23"
---

# Screens — llm-players

> The canonical **screen manifest** — every screen in every state — produced by `screens` (between
> `api` and `tasks`) and read by `tasks` (each `ui` task cites SCR ids + states), `implement`
> (builds the screen to the declared states) and `review` (the built screen must match this).
> Downstream stages reference **only this manifest** — never the raw Figma / `.pen` file.

## Source

- **Tool:** code. `docs/design-system.md` still does not exist, so this manifest uses `code` mode by default, as auto-play-game did. That is not a degradation: no Figma or Pencil canon was ever chosen.
- **File:** inline wireframes below.
- **This is a delta** on [auto-play-game `screens.md`](../auto-play-game/screens.md). Every state, rule and wireframe there still holds unless a row below changes it. SCR-03 is unchanged.
- **Component inventory used:** the primitives of the shipped `session-service/src/main/resources/static/index.html`, as auto-play-game's manifest names them: `Board`, `Cell` (+ `--win`), `Button`, `StatusLine`, `MoveLog` (with its `placeholder` row), `StrategyPicker` (a labelled native `<select>`) and `Notice` (`error` / `info`, `role="alert"`).
- **Inputs:** `ux-flows.md` (SCR-01, SCR-02; SCR-03 unchanged), `sad.md` §6 (Critical flows 1–3, Flows 4–5), ADR-0006, `contracts/openapi.yaml`, `contracts/events.md`, `spec.md` §5.
- **Confirmed with the owner (2026-12-23):** SCR-01 as derived; SCR-02 with the session-details call on follow, flagged as a Flow 5 sequence gap (below).

## Screens

**Rules that hold on every screen (new in this feature; auto-play-game's rules still apply)**

- **Each player's strategy and language model is known before any move is drawn.**
  - After the page's own Start, it takes them from the `createSession` response, with no extra wait, so "thinking" can show within 500 ms of Start (AC-17).
  - When it follows a session from a link or a reload, it calls `GET /api/v1/sessions/{id}` alongside opening the stream (ADR-0006: "from the create response or the session details").
  - A `404` there leads to SCR-03, exactly like a refused stream.
  - Any other failure of that call only drops the Players line and the thinking row. The board and the log still follow the stream.
- **The thinking row.** The page shows "#N P is thinking…" as the last `MoveLog` row (the existing `placeholder` style) **iff** all of these hold:
  - the simulation is running (start accepted, or the stream is open with no terminal event);
  - the engine's game status is `IN_PROGRESS`;
  - the player to move uses the `model` strategy.

  The player to move is X when the number of drawn moves is even, O otherwise. N is that count + 1. The row is recomputed after every `move` event and removed on `finished` / `errored`. It is never sent by the server (ADR-0006, no new event).
- **The origin is shown on every row, in every session** (AC-04, AC-12). Each `MoveLog` row is the auto-play-game text ("#N X → row r, col c") followed by one `OriginTag`:

  | `origin.kind` | `OriginTag` text | Variant |
  |---|---|---|
  | `STRATEGY` | `strategy` | `--strategy` (muted) |
  | `MODEL` | `model · <attempts> attempt(s) · <t> s` | `--model` (accent) |
  | `FALLBACK` | `fallback · <attempts> attempt(s) · <t> s · <reason>` | `--fallback` (warning), never styled like `--model` |

  - `<t>` is `thinkingTimeMs / 1000` with one decimal, for example `1.8 s` and `10.0 s`.
  - `<reason>` maps `NO_USABLE_ANSWER` to "no usable answer", `NO_ANSWER_IN_TIME` to "no answer in time", and `PROVIDER_TEMPORARILY_UNAVAILABLE` to "the model provider was temporarily unavailable".
- **Replayed rows look exactly like live ones.** The `move` payload is the same either way (AC-12).
- **Only the system's own wording is shown** (AC-16):
  - error `Notice`s show the contract's fixed `detail` / `message`;
  - `unavailableReason` is shown as-is;
  - the page never shows anything the provider wrote, because the contract carries nothing the provider wrote.
- **Language model ids are shown verbatim** (for example `Qwen/Qwen3.5-9B`) in pickers, the Players line and notices. They are operator configuration, not user input.

### SCR-01 — Game page, no session followed

The demo viewer chooses a strategy for X and for O and, for each model player, a language model from the offered list, then presses Start (US-01, US-05, US-10).

| State | Trigger / condition | Components (from the inventory) | Source-ref |
|---|---|---|---|
| loading | Unchanged (auto-play-game): `GET /api/v1/strategies` in flight, everything disabled, "Loading strategies…". No language model picker is shown yet | `StrategyPicker` ×2 (disabled), `Button` (disabled), `Board`, `StatusLine` | auto-play-game wireframe A |
| default — key configured | `listStrategies` returned `modelStrategy.available = true` (AC-19, Critical flow 1 "a key is configured"). Each `StrategyPicker` lists `strategies` (which now include `model`), preselected as before (X = `rule-based`, O = `random`). **As soon as a player's strategy is `model`**, a second `StrategyPicker` labelled "<P> model:" appears beside it. It lists `modelStrategy.languageModels` in the operator's order, with `defaultLanguageModel` preselected. Switching the strategy away from `model` hides it again and drops its value from the request. Start sends `languageModelX` / `languageModelO` only for model players (contract `SessionCreate`). Status: "Choose a strategy for X and O, then press Start." | `StrategyPicker` ×2 (strategy), `StrategyPicker` ×0–2 (language model), `Button` "Start Simulation", `Board`, `StatusLine` | wireframe A1 |
| default — no key | `listStrategies` returned `modelStrategy.available = false` (AC-13, Critical flow 1 "no model provider key is configured"). Each `StrategyPicker` lists `strategies` (random, rule-based) plus a **disabled** option "model (unavailable)", using `modelStrategy.id`. A `StatusLine` under the controls reads "Model strategy unavailable: " + `unavailableReason` ("No model provider key is configured."). There is no language model picker. Random and rule-based play as before | `StrategyPicker` ×2 (with a disabled option), `Button`, `Board`, `StatusLine` ×2 | wireframe A2 |
| starting (loading) | Unchanged mechanics: create, then start, are in flight and everything is disabled, including the language model pickers. On `202` → SCR-02 `empty`. The page already knows each player's strategy and model from the create response | `StrategyPicker` ×2–4 (disabled), `Button` "Starting…" (disabled), `Board`, `StatusLine` | auto-play-game wireframe B |
| error — language model not offered | Create answered `422 session.language_model_not_offered` (AC-03, AC-15, Critical flow 1 first refusal). No session. `Notice` shows the Problem `detail`, which names the offered models. Every language model picker is refilled from `availableLanguageModels`, keeping its value if it is still offered and falling back to the first entry otherwise. Start is enabled again. The page itself only reaches this if the operator's list changed since the page loaded | `Notice` (error), `StrategyPicker`s, `Button`, `Board`, `StatusLine` | wireframe C1 |
| error — language model not allowed | Create answered `422 session.language_model_not_allowed` (AC-03). `Notice` shows the `detail` ("A language model can be chosen only with the model strategy."). The page never sends this itself, because it drops the value with the picker. The row exists so that any refusal is shown, not swallowed | `Notice` (error), `StrategyPicker`s, `Button`, `Board`, `StatusLine` | wireframe C1 (text differs) |
| error — model unavailable | Create answered `422 session.model_unavailable` (AC-13). `Notice` shows the `detail` ("No model provider key is configured."). The page then reloads the strategies, which brings it to `default — no key`. Reachable only if the configuration changed since the page loaded | `Notice` (error), `StrategyPicker`s, `Button`, `Board`, `StatusLine` | wireframe C1 (text differs) |
| error — model-session limit reached | Create answered `422 session.model_limit_reached` (AC-14, Critical flow 1 limit branch). No session. `Notice` reads "Too many games with a language model are running. Try again shortly." (the `detail`). The choices are kept, and Start is enabled again. A Start without a model player is not affected | `Notice` (error), `StrategyPicker`s, `Button`, `Board`, `StatusLine` | wireframe C1 (text differs) |
| error — unknown strategy / limit reached / couldn't start | Unchanged (auto-play-game AC-02, AC-03). The `unknownStrategy` refill from `availableStrategies` now also re-shows `model` when it is listed | `Notice` (error), `StrategyPicker`s, `Button`, `Board`, `StatusLine` | auto-play-game wireframe C |
| empty | N/A: `strategies` is a fixed allow-list, and `languageModels` has at least one entry when the model strategy is available (contract `minItems: 1`). Without a key, the list is absent on purpose, which is the `default — no key` state, not an empty one | — | — |
| validation | N/A: all inputs are `<select>`s filled from the server, and a language model picker always holds a selection (the default). Server-side refusals are the `error` rows | — | — |
| success | N/A: an accepted Start leaves for SCR-02 | — | — |

```text
A1 — default, key configured (X = model)     A2 — default, no key
+----------------------------------------+  +----------------------------------------+
| Distributed Tic Tac Toe                |  | Distributed Tic Tac Toe                |
|                                        |  |                                        |
| X: [ model        v]                   |  | X: [ rule-based   v]                   |
|    X model: [ Qwen/Qwen3.5-9B      v]  |  | O: [ random       v]                   |
|            (default preselected;       |  |    options: random, rule-based,        |
|             options in operator order) |  |    model (unavailable) — disabled      |
| O: [ random       v]                   |  | [ Start Simulation ]                   |
| [ Start Simulation ]                   |  | Model strategy unavailable: No model   |
|                                        |  | provider key is configured.            |
|   (empty board, as before)             |  |   (empty board, as before)             |
| Choose a strategy for X and O, then    |  | Choose a strategy for X and O, then    |
| press Start.                           |  | press Start.                           |
+----------------------------------------+  +----------------------------------------+

C1 — error (not offered shown; not allowed / model unavailable / model limit use the same slot)
+----------------------------------------+
| Distributed Tic Tac Toe                |
| X: [ model v]  X model: [ <first> v]   |
| O: [ random v]                         |
| [ Start Simulation ]                   |
| +------------------------------------+ |
| | ! Choose an offered language model | |
| |   for each model player. Offered:  | |
| |   Qwen/Qwen3.5-9B, zai-org/GLM-... | |
| +------------------------------------+ |
|   (empty board, as before)             |
+----------------------------------------+
```

### SCR-02 — Game page, following a session

The demo viewer watches one session live, with each move's origin and the thinking state of a model player, until it finishes or errors (US-02, US-03, US-04). The Start controls, including the language model pickers, stay available for a new Start.

| State | Trigger / condition | Components (from the inventory) | Source-ref |
|---|---|---|---|
| loading (connecting) | As in auto-play-game, plus: when following from a link or a reload, `GET /api/v1/sessions/{id}` is in flight alongside the stream. A `404` from either → SCR-03. Board and log empty, status "Connecting…" | `Board`, `MoveLog` (empty), `StatusLine` "Connecting…", Start controls | auto-play-game wireframe D |
| empty — waiting | Running, no move confirmed yet, and **X does not use the model strategy**. Unchanged: `MoveLog` reads "Waiting for the first move…". New: a `StatusLine` "Players: X random · O model (Qwen/Qwen3.5-9B)" | `Board`, `MoveLog` (placeholder), `StatusLine` ×3 (Players / Game / Simulation), Start controls | wireframe D1 (placeholder text differs) |
| empty — thinking | Running, no move confirmed yet, and **X uses the model strategy** (AC-01, AC-17, Critical flow 1 "X shown as thinking at once"). `MoveLog` reads "#1 X is thinking…" instead of "Waiting for the first move…", within 500 ms of the start response (spec §6 First sign of life). Players line names X's language model (AC-01) | `Board`, `MoveLog` (thinking row), `StatusLine` ×3, Start controls | wireframe D1 |
| default (live) | `move` events arrive, replayed and then live (AC-04, AC-12, Critical flow 2, Flows 4–5). Each row is "#N P → row r, col c" plus its `OriginTag`. After each row, the thinking row is recomputed: if the next player uses the model strategy and the game is in progress, "#N+1 P is thinking…" ends the log (AC-17). In model against model, it alternates X and O (AC-02). A reload or second tab shows the same rows and tags, and recomputes the thinking row from the replay (AC-12, Flow 5) | `Board`, `Cell`s, `MoveLog` (+ `OriginTag` per row, + thinking row), `StatusLine` ×3, Start controls | wireframe E1 |
| reconnecting | Unchanged (auto-play-game). The thinking row stays as it was. The replay after `Last-Event-ID` adds any missed rows with their tags, none repeated (Flow 5) | as `default (live)` + `StatusLine` "Connection lost — reconnecting…" | auto-play-game wireframe E + reconnect line |
| success — won / draw | Unchanged (auto-play-game AC-05, AC-06). The thinking row is removed. Every row keeps its `OriginTag` (Flow 4 "every row keeps its origin") | `Board` + `Cell--win`, `MoveLog` (+ `OriginTag`), `StatusLine` ×3, Start controls | auto-play-game wireframe F, with tags as in E1 |
| error — provider refused | `errored` with `kind` `PROVIDER_KEY_REFUSED` / `PROVIDER_CREDIT_EXHAUSTED` / `PROVIDER_MODEL_UNAVAILABLE` (AC-09, Critical flow 3 first branch; also replayed after a reload, Flow 5). `Notice` shows `message`, for example "The model provider refused the key.". The thinking row is removed. The board and log stay at the last confirmed move, with no fallback row (AC-09). Game: In progress · Simulation: errored | `Notice` (error), `Board`, `MoveLog` (+ `OriginTag`), `StatusLine` ×3, Start controls | wireframe G1 |
| error — provider or strategy failed | `errored` with `kind` `PROVIDER_FAILED` or `STRATEGY_FAILED` (AC-10b, Critical flow 3 second branch). `Notice` shows "The model provider failed unexpectedly." or "The model strategy failed.". Otherwise as `error — provider refused` | `Notice` (error), `Board`, `MoveLog`, `StatusLine` ×3, Start controls | wireframe G1 (text differs) |
| error — engine kinds | Unchanged (auto-play-game: engine unavailable, game lost, rule refused), now also when the refused or unsendable move was a model or fallback move (AC-11, Critical flow 3 engine branch). The thinking row is removed. No fallback row replaces a refused move. The notice names the engine, never the model provider (AC-10) | `Notice` (error), `Board`, `MoveLog`, `StatusLine` ×3, Start controls | auto-play-game wireframe G |
| starting / error — start refused | Unchanged mechanics (auto-play-game AC-04), with the SCR-01 refusals added: `language_model_not_offered`, `language_model_not_allowed`, `model_unavailable`, `model_limit_reached`. A refused Start keeps following the current session, whose board, log, thinking row and link are unchanged (ux-flows Flow US-06) | `Notice` (error, in the controls area), the rest as the current state | auto-play-game wireframe E + notice under Start |
| loading — details failed | The `GET /sessions/{id}` call failed with anything but `404` (network, `500`). The stream still drives the board and the log, **with** `OriginTag`s (they come in the `move` payload). Only the Players line and the thinking row are left out, because the page cannot tell who is a model player. No `Notice`: nothing the viewer did failed | `Board`, `MoveLog` (+ `OriginTag`), `StatusLine` ×2 (Game / Simulation), Start controls | wireframe E1 without the Players line and the thinking row |
| validation | N/A: as in auto-play-game. Cells take no input (AC-17) | — | — |

```text
D1 — empty, thinking (X = model)
+----------------------------------------------------+
| Distributed Tic Tac Toe                            |
| X: [ model v] X model: [ Qwen/Qwen3.5-9B v]        |
| O: [ random v]          [ Start Simulation ]       |
|                                                    |
|   +----+----+----+   Moves                         |
|   |    |    |    |   #1 X is thinking…             |
|   +----+----+----+                                 |
|   |    |    |    |                                 |
|   +----+----+----+                                 |
|   |    |    |    |                                 |
|   +----+----+----+                                 |
| Players: X model (Qwen/Qwen3.5-9B) · O random      |
| Game: In progress                                  |
| Simulation: running                                |
+----------------------------------------------------+

E1 — default (live), model against random
+-------------------------------------------------------------------------------+
| Distributed Tic Tac Toe                                                       |
| (controls as in D1)                                                           |
|                                                                               |
|   +----+----+----+   Moves                                                    |
|   | X  |    |    |   #1 X → row 2, col 2  [model · 1 attempt · 1.8 s]          |
|   +----+----+----+   #2 O → row 3, col 3  [strategy]                          |
|   |    | X  |    |   #3 X → row 1, col 1  [fallback · 3 attempts · 10.0 s ·   |
|   +----+----+----+                         no answer in time]                 |
|   |    |    | O  |   #4 O → row 1, col 3  [strategy]                          |
|   +----+----+----+   #5 X is thinking…                                        |
| Players: X model (Qwen/Qwen3.5-9B) · O random                                 |
| Game: In progress                                                             |
| Simulation: running                                                           |
|  ([…] = OriginTag; fallback is styled as a warning, never like model)        |
+-------------------------------------------------------------------------------+

G1 — error, provider refused (provider or strategy failed uses the same slot)
+----------------------------------------------------+
| Distributed Tic Tac Toe                            |
| (controls as in D1)                                |
| +------------------------------------------------+ |
| | ! The model provider refused the key.          | |
| +------------------------------------------------+ |
|   +----+----+----+   Moves                         |
|   |    |    |    |   #1 X → row 2, col 2 [model …] |
|   +----+----+----+   #2 O → row 3, col 3 [strategy]|
|   (board frozen at the last confirmed move;        |
|    no thinking row, no fallback row)               |
| Players: X model (Qwen/Qwen3.5-9B) · O random      |
| Game: In progress                                  |
| Simulation: errored                                |
+----------------------------------------------------+
```

### SCR-03 — Game page, session unavailable

Unchanged (auto-play-game `screens.md` SCR-03). The only new entry is that a `404` from the session-details call on follow now leads here too, with the same text and nothing echoed (AC-16).

## Flagged for upstream (not decided here)

- **Sequence gap, owner `sequences`, due before `tasks`:** `sad.md` Flow 5 says "The page reads a session only through its stream", and its reload branch draws no session-details call. ADR-0006 and this manifest have the page read the session details on follow, so it knows each player's strategy and language model (AC-01, and the thinking row after a reload). Flow 5's UI branch should gain "UI→S: fetch the session details" next to "follow the session stream", with the 404 → SCR-03 note. Owner confirmed (2026-12-23).

## New components

| Component | Why no existing primitive fits | Registered in design-system |
|---|---|---|
| `OriginTag` | An inline badge after each `MoveLog` row, in variants `--strategy`, `--model` and `--fallback`, holding the origin text (AC-04). US-02 requires that a fallback move is never mistaken for the model's choice, so the origin must be visually distinct inside the row. `StatusLine` is a block-level muted line, `Notice` is an announced alert box, and the inventory has no inline label. `--fallback` uses a warning colour, a new CSS token (for example `--warn-bg` / `--warn-border`), and is never coloured like `--model` | pending (no `docs/design-system.md`; record it in architecture-map §Frontend, as for `StrategyPicker` and `Notice`) |
