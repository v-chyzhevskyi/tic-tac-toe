---
status: draft            # draft | approved
feature_size: "M"
tool: "code"
updated_at: "2026-12-22"
---

# Screens — auto-play-game

> The canonical **screen manifest** — every screen in every state — produced by `screens` (between
> `api` and `tasks`) and read by `tasks` (each `ui` task cites SCR ids + states), `implement`
> (builds the screen to the declared states) and `review` (the built screen must match this).
> Downstream stages reference **only this manifest** — never the raw Figma / `.pen` file.

## Source

- **Tool:** code. `docs/design-system.md` does not exist yet, so this manifest uses `code` mode by default. That is not a degradation: no Figma or Pencil canon was ever chosen.
- **File:** inline wireframes below.
- **Component inventory used:** with no design system, the inventory is the one in `docs/architecture-map.md` §Frontend / UI foundation ("Shared primitives: … the board grid, a start button and a status/move log") plus the scaffolded `session-service/src/main/resources/static/index.html`, which already defines the CSS tokens and `.board`, `.cell`, `button` and `#status`:

  | Component | What it is | Where it exists today |
  |---|---|---|
  | `Board` | 3×3 CSS grid, `aria-label="Game board"` | scaffold `.board` |
  | `Cell` | one square of the board, shows `X` / `O` / empty; modifier `--win` highlights a winning cell | scaffold `.cell` (the `--win` modifier is added by this feature) |
  | `Button` | primary action button with a `:disabled` style | scaffold `button` |
  | `StatusLine` | one muted line of text, optionally with a label ("Game:", "Simulation:") | scaffold `#status` |
  | `MoveLog` | ordered list of confirmed moves | named in architecture-map §Frontend, not yet in the scaffold |

- **Inputs:** `ux-flows.md` (SCR-01..SCR-03), `sad.md` §6 (Critical flows 1–3, Flows 4–5), `contracts/openapi.yaml` (session tag), `contracts/events.md`, `spec.md` §5.

## Screens

**Rules that hold on every screen**

- **One page.** SCR-01..03 are views of the one `static/index.html`, picked by the link. No `?session=` → SCR-01. With `?session=<id>` → SCR-02, which turns into SCR-03 if the stream is refused (ADR-0002, `ux-flows.md` §Platform decisions).
- **The link changes only after Start is accepted.** The page writes `?session=<id>` (with `history.replaceState`) only after **both** create and start succeed (Flow 4 "the link names session B"). So the page never puts a created-but-never-started session in the link.
- **Watch-only (AC-17).** `Cell`s are plain elements. They are not buttons, carry no click handler and take no focus. The page has no control that places a move.
- **Reconnecting never restarts (AC-18).** Following a session uses only `GET /api/v1/sessions/{id}/events`. On load, reload or reconnect the page never calls `POST …/start`.
- **Only confirmed moves (AC-12).** The board and `MoveLog` change only on a `move` event. A `move` whose `seq` is already drawn is ignored (events.md client rule, ADR-0006).
- **Game status and simulation state are two separate values (AC-12).** Two labelled `StatusLine`s: **Game:** the engine's `gameStatus` (`In progress` / `X won` / `O won` / `Draw`) and **Simulation:** the session state (`created` / `running` / `finished` / `errored`). The page derives the simulation state as follows. `created` shows between the create and start responses. `running` shows from the start response, or, when following from a link, once the stream is open and no terminal event has come. `finished` shows on a `finished` event and `errored` on an `errored` event.
- **Terminal events close the stream.** On `finished` or `errored` the page calls `eventSource.close()` (events.md §Stream lifecycle 4).
- **Cell coordinates in the log are 1-based** for people: the contract's `{row: 0, col: 1}` is shown as "row 1, col 2".
- **Accessibility:** `MoveLog` is an `<ol>` with `aria-live="polite"`. `Notice` uses `role="alert"`. `StrategyPicker` uses a real `<label for>`.

### SCR-01 — Game page, no session followed

The demo viewer picks a strategy for X and for O and presses Start (US-01). Entry: the page opens with no `?session=`, or the viewer presses "Start a new game" on SCR-03.

| State | Trigger / condition | Components (from the inventory) | Source-ref |
|---|---|---|---|
| loading | Page opened, `GET /api/v1/strategies` in flight. Both pickers and Start are disabled. Status reads "Loading strategies…" (`listStrategies` fills the pickers, contract §/api/v1/strategies) | `NEW: StrategyPicker` ×2 (disabled), `Button` (disabled), `Board` + 9 empty `Cell`, `StatusLine` | wireframe A |
| default | Strategies loaded. Each picker lists `StrategyCatalog.strategies`, preselected to X = `rule-based` and O = `random` (the AC-01 example) when offered, otherwise to the first entry. Start is enabled. Status reads "Choose a strategy for X and O, then press Start." | `NEW: StrategyPicker` ×2, `Button` "Start Simulation", `Board` + 9 empty `Cell`, `StatusLine` | wireframe B |
| starting (loading) | Start pressed. `POST /api/v1/sessions`, then `POST …/{id}/start`, are in flight (Flow 4, AC-01). Start is disabled and reads "Starting…", and the pickers are disabled. On `202` → SCR-02 (state `empty`) | `NEW: StrategyPicker` ×2 (disabled), `Button` "Starting…" (disabled), `Board`, `StatusLine` "Simulation: created" once the create response is in | wireframe B (button label only) |
| error — unknown strategy | Create answered `422` `session.unknown_strategy` (AC-02, Flow 4 alt 1). No session is created. `Notice` shows the Problem `detail`, which names the available strategies. The pickers are refilled from `availableStrategies`. The page stays on SCR-01 and Start is enabled again | `NEW: Notice` (error), `NEW: StrategyPicker` ×2, `Button`, `Board`, `StatusLine` | wireframe C |
| error — limit reached | Create answered `422` `session.limit_reached` (AC-03, Flow 4 alt 2). No session is created. `Notice` reads "Too many games are running. Try again shortly." (Problem `detail`). The page stays on SCR-01 and Start is enabled again | `NEW: Notice` (error), `NEW: StrategyPicker` ×2, `Button`, `Board`, `StatusLine` | wireframe C (text differs) |
| error — couldn't start | Any other failure of Start: create `400 session.invalid_request`, start `404 session.not_found` or `409 session.already_started`, or a network failure of either call (contract responses on `createSession` / `startSimulation`). `Notice` reads "Couldn't start the game." plus the Problem `detail` when there is one. The page stays on SCR-01 and does not write the link. Start is enabled again. If `GET /strategies` itself fails, the same `Notice` shows and Start stays disabled | `NEW: Notice` (error), `NEW: StrategyPicker` ×2, `Button`, `Board`, `StatusLine` | wireframe C (text differs) |
| empty | N/A: the strategy list is a fixed allow-list (`StrategyCatalog`) and is never empty. The empty board is this screen's default, not an empty state | — | — |
| validation | N/A: the only inputs are two `<select>`s filled from the catalog. There is no free text. The server-side guard against an unknown strategy is the `error — unknown strategy` row | — | — |
| success | N/A: an accepted Start leaves this screen for SCR-02 (`empty`) | — | — |

```text
A — loading                                 B — default
+----------------------------------------+  +----------------------------------------+
| Distributed Tic Tac Toe                |  | Distributed Tic Tac Toe                |
|                                        |  |                                        |
| X: [ ……………        v] (disabled)        |  | X: [ rule-based   v]                   |
| O: [ ……………        v] (disabled)        |  | O: [ random       v]                   |
| [ Start Simulation ] (disabled)        |  | [ Start Simulation ]                   |
|                                        |  |                                        |
|   +----+----+----+                     |  |   +----+----+----+                     |
|   |    |    |    |                     |  |   |    |    |    |                     |
|   +----+----+----+                     |  |   +----+----+----+                     |
|   |    |    |    |                     |  |   |    |    |    |                     |
|   +----+----+----+                     |  |   +----+----+----+                     |
|   |    |    |    |                     |  |   |    |    |    |                     |
|   +----+----+----+                     |  |   +----+----+----+                     |
| Loading strategies…                    |  | Choose a strategy for X and O, then    |
|                                        |  | press Start.                           |
+----------------------------------------+  +----------------------------------------+

C — error (unknown strategy shown; limit-reached / couldn't-start use the same slot)
+----------------------------------------+
| Distributed Tic Tac Toe                |
|                                        |
| X: [ rule-based   v]                   |
| O: [ random       v]                   |
| [ Start Simulation ]                   |
| +------------------------------------+ |
| | ! That strategy is not offered.    | |
| |   Available strategies: random,    | |
| |   rule-based.                      | |
| +------------------------------------+ |
|   (empty board, as in B)               |
+----------------------------------------+
```

### SCR-02 — Game page, following a session

The demo viewer watches one session live until it finishes or errors (US-02, US-03, US-04). The Start controls stay available, and an accepted Start switches the page to the new session (AC-04). Entry: Start accepted, a reload, or opening a link with `?session=<id>`.

| State | Trigger / condition | Components (from the inventory) | Source-ref |
|---|---|---|---|
| loading (connecting) | `EventSource` on `…/{id}/events` is opening and the replay has not arrived yet (Critical flows 1 and 3, "follow the session's live stream"). Board and log are empty. Status reads "Connecting…". On a `404` before the stream opens (`onerror` with `readyState = CLOSED`) → SCR-03 | `NEW: StrategyPicker` ×2, `Button` "Start Simulation", `Board` + empty `Cell`s, `MoveLog` (empty), `StatusLine` "Connecting…" | wireframe D |
| empty | The stream is open, the session is running and no move is confirmed yet (AC-01: first move ≤ 2 s at the default pace; AC-07c: while the engine is down and the retry budget is not spent). `MoveLog` reads "Waiting for the first move…". Game: In progress · Simulation: running | `Board` + empty `Cell`s, `MoveLog` (placeholder row), `StatusLine` ×2 (Game / Simulation), Start controls | wireframe D (status lines filled) |
| default (live) | `move` events arrive, from the replay of moves 1..N and then live (AC-05, AC-06, AC-12, Critical flows 1 and 3). Each one puts `X` / `O` in its `Cell` and appends "#N X → row r, col c" to `MoveLog`, in `seq` order. A `seq` that is already drawn is ignored. Game: In progress · Simulation: running | `Board` + `Cell`s, `MoveLog`, `StatusLine` ×2, Start controls | wireframe E |
| reconnecting | The stream drops mid-game and `EventSource` retries on its own (`onerror` with `readyState = CONNECTING`; ux-flows Flow US-02 "connection drops" → US-03, Critical flow 3). The board and log stay as they are, Game and Simulation do not change, and a third `StatusLine` reads "Connection lost — reconnecting…". When the stream reopens, the replay after `Last-Event-ID` fills any gap and the page goes back to `default`, `success` or `error` | `Board`, `MoveLog`, `StatusLine` ×3, Start controls | wireframe E + reconnect line |
| success — won | `finished` event with `gameStatus = WON` (AC-05, Critical flow 1; also replayed for an already-finished session, AC-06). The three `winningLine` cells get `Cell--win`. Game: "X won" (or "O won") · Simulation: finished. Stream closed, no further updates | `Board` + `Cell`/`Cell--win`, `MoveLog`, `StatusLine` ×2, Start controls | wireframe F |
| success — draw | `finished` event with `gameStatus = DRAW` (AC-05, AC-06). Game: Draw · Simulation: finished. Stream closed, no further updates | `Board` + `Cell`s, `MoveLog`, `StatusLine` ×2, Start controls | wireframe F (no highlight, "Draw") |
| error — engine unavailable | `errored` event with `kind = ENGINE_UNAVAILABLE` (AC-07 mid-game, AC-07c at Start with 0 moves; Critical flow 2, Flow 5; replayed on reconnect, AC-06). `Notice` reads "The game engine is unavailable." The board stays at the last confirmed move (empty for AC-07c). Game: In progress (the engine's last status) · Simulation: errored. Stream closed | `NEW: Notice` (error), `Board`, `MoveLog`, `StatusLine` ×2, Start controls | wireframe G |
| error — game lost | `errored` event with `kind = GAME_LOST` (AC-09, Critical flow 2). `Notice` reads "The game engine lost this game." It never says "not found". Board at the last confirmed move. Game: In progress · Simulation: errored. Stream closed | `NEW: Notice` (error), `Board`, `MoveLog`, `StatusLine` ×2, Start controls | wireframe G (text differs) |
| error — rule refused | `errored` event with `kind = RULE_REFUSED` (AC-07b, Critical flow 2). `Notice` shows `message`, the engine's plain-language `detail` naming the broken rule. Board at the last confirmed move. Game: In progress · Simulation: errored. Stream closed | `NEW: Notice` (error), `Board`, `MoveLog`, `StatusLine` ×2, Start controls | wireframe G (text differs) |
| starting (loading) | Start pressed while following session A (AC-04, Flow 4). The Start button is disabled and reads "Starting…", and A keeps updating. On `202` the page closes A's stream, writes `?session=<B>`, clears the board and log, and enters `loading (connecting)` for B. A plays on unseen | Start controls (disabled), the rest as in the current state of A | wireframe E (button label only) |
| error — start refused | Start pressed while following A and refused: `422 unknown_strategy` (AC-02), `422 limit_reached` (AC-03), or any other create/start failure (same texts as SCR-01). A `Notice` under the Start button shows the message. The page **keeps following A** and its board, log and link are unchanged (Flow 4 postcondition) | `NEW: Notice` (error, in the controls area), the rest as in the current state of A | wireframe E + notice under Start |
| validation | N/A: this screen takes no input except the Start controls, which are covered by `starting` / `error — start refused`. Clicking a `Cell` does nothing (AC-17) | — | — |

```text
D — loading (connecting) / empty
+----------------------------------------+
| Distributed Tic Tac Toe                |
| X: [ rule-based v]  O: [ random v]     |
| [ Start Simulation ]                   |
|                                        |
|   +----+----+----+   Moves             |
|   |    |    |    |   Waiting for the   |
|   +----+----+----+   first move…       |
|   |    |    |    |                     |
|   +----+----+----+                     |
|   |    |    |    |                     |
|   +----+----+----+                     |
| Game: In progress                      |
| Simulation: running                    |
|  (connecting: one line "Connecting…")  |
+----------------------------------------+

E — default (live)                           F — success (won)
+----------------------------------------+  +----------------------------------------+
| Distributed Tic Tac Toe                |  | Distributed Tic Tac Toe                |
| X: [ rule-based v]  O: [ random v]     |  | X: [ rule-based v]  O: [ random v]     |
| [ Start Simulation ]                   |  | [ Start Simulation ]                   |
|                                        |  |                                        |
|   +----+----+----+   Moves             |  |   +====+====+====+   Moves             |
|   | X  |    |    |   1. X → row 1,col 1|  |   # X  # X  # X  #   1. X → row 1,col 1|
|   +----+----+----+   2. O → row 2,col 2|  |   +====+====+====+   2. O → row 2,col 2|
|   |    | O  |    |   3. X → row 1,col 2|  |   |    | O  |    |   3. X → row 1,col 2|
|   +----+----+----+                     |  |   +----+----+----+   4. O → row 3,col 3|
|   |    |    |    |                     |  |   |    |    | O  |   5. X → row 1,col 3|
|   +----+----+----+                     |  |   +----+----+----+                     |
| Game: In progress                      |  | Game: X won                            |
| Simulation: running                    |  | Simulation: finished                   |
| (reconnecting adds:                    |  |  (# = Cell--win highlight;             |
|  "Connection lost — reconnecting…")    |  |   draw: no highlight, "Game: Draw")    |
+----------------------------------------+  +----------------------------------------+

G — error (engine unavailable shown; game lost / rule refused use the same slot)
+----------------------------------------+
| Distributed Tic Tac Toe                |
| X: [ rule-based v]  O: [ random v]     |
| [ Start Simulation ]                   |
| +------------------------------------+ |
| | ! The game engine is unavailable.  | |
| +------------------------------------+ |
|   +----+----+----+   Moves             |
|   | X  |    |    |   1. X → row 1,col 1|
|   +----+----+----+   2. O → row 2,col 2|
|   |    | O  |    |                     |
|   +----+----+----+   (board frozen at  |
|   |    |    |    |    last confirmed   |
|   +----+----+----+    move)            |
| Game: In progress                      |
| Simulation: errored                    |
+----------------------------------------+
```

### SCR-03 — Game page, session unavailable

The page cannot show the session in the link (US-09, AC-16). Entry: the `?session=<id>` stream is refused with `404 session.not_found` before it opens. `EventSource` reports this as `onerror` with `readyState = CLOSED` (events.md §Channel).

| State | Trigger / condition | Components (from the inventory) | Source-ref |
|---|---|---|---|
| default (error) | Unknown, mistyped, made-up or retention-expired id (AC-16, Critical flow 3 alt, Flow US-09). `Notice` reads exactly **"This game can't be shown. It may have expired, or the link may be wrong."**, the same text in every case. It does not echo the id and shows no board, moves or other session data. `Button` "Start a new game" removes `?session=` from the link (`history.replaceState`) and shows SCR-01 (`loading`) | `NEW: Notice` (info), `Button` "Start a new game" | wireframe H |
| loading | N/A: looking up the session is SCR-02's `loading (connecting)` state, which turns into this screen on the 404 | — | — |
| empty | N/A: the screen holds no list or collection | — | — |
| validation | N/A: the screen has no input | — | — |

```text
H — default (error)
+----------------------------------------+
| Distributed Tic Tac Toe                |
|                                        |
| +------------------------------------+ |
| | This game can't be shown. It may   | |
| | have expired, or the link may be   | |
| | wrong.                             | |
| +------------------------------------+ |
| [ Start a new game ]                   |
+----------------------------------------+
```

## New components

| Component | Why no existing primitive fits | Registered in design-system |
|---|---|---|
| `StrategyPicker` | A labelled native `<select>` per player, filled from `GET /api/v1/strategies` (AC-01, AC-02). The inventory has no input primitive. `Button` and `StatusLine` cannot hold a choice | pending (no `docs/design-system.md` yet; record it in architecture-map §Frontend or a future design system) |
| `Notice` | A boxed message with `role="alert"`, in variants `error` and `info`, for Start refusals (AC-02, AC-03), the errored reason (AC-07, AC-07b, AC-07c, AC-09) and the unavailable session (AC-16). `StatusLine` is a muted routine line, and SCR-02 must show the error reason **at the same time as** the Game / Simulation lines (AC-12). So the reason needs its own visually distinct, announced element | pending (as above) |
