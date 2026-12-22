---
status: draft
feature_size: "M"
updated_at: "2026-12-22"
---

# UX flows — auto-play-game

> User flows for every UI-touching §4 user story, produced by `ux-flows` (after `clarify`, before
> `design`) and read by `design` (evidence for the target-surface + UI-architecture decisions),
> `sequences` (UI-driven flows align on SCR ids), `screens` (details every inventory row) and
> `plan-tests` (the e2e-through-UI paths). **Always markdown + mermaid `flowchart`**, whatever the
> design tool — this artifact is flow-altitude, not visual design.

## Platform decisions

- **Posture:** desktop-first. There is no `docs/design-system.md` yet, so this is a code-mode assumption: the hiring reviewer runs the system locally and opens the page in a desktop browser on a laptop. The page has to work in a narrow window, but nothing is tuned for phones.
- **One page, no navigation.** Everything the demo viewer does happens on one game page. The "screens" below are distinct views of that page (no session followed, following a session, session unavailable), not separate pages.
- **Watch-only.** The page has no control that places a move. Its only actions are choosing a strategy for X and for O and pressing Start (§3, AC-17).
- **The followed session is addressable.** Whichever session the page follows is part of the page link, so a reload follows the same session and the link opens it in another tab (AC-06). How the link carries the session identifier is left to `design`.
- **Start stays available while watching.** Pressing Start again creates a new session and the page switches to it. The previous session plays on unseen (AC-04). Nothing lets the viewer cancel or pause (§3).
- **Reconnecting never restarts a game.** Reloading, reconnecting or opening a link only follows a session. It never asks for that session's simulation again (AC-18).
- **Design input, not decided here:** the live-push mechanism and how the page reconnects after a dropped connection; what the page shows when the session service itself cannot be reached (the spec has no AC for this).

## Screen inventory

| ID | Screen | Purpose | Entry | Exit |
|---|---|---|---|---|
| SCR-01 | Game page, no session followed | Choose a strategy for X and for O and press Start | Opening the page without a session in its link; "start a new game" from SCR-03 | Start accepted → SCR-02; Start refused → stays on SCR-01 with a message |
| SCR-02 | Game page, following a session | Watch one session: board, move log, game status and simulation state, live until it finishes or errors; Start stays available | Start accepted (from SCR-01 or SCR-02); reload or reconnect; opening a link to a known session | Start accepted again → SCR-02 following the new session; otherwise none (the result or error view is terminal) |
| SCR-03 | Game page, session unavailable | Say, in one message that is the same for every case, that this session cannot be shown, and point to starting a new game | Opening a link (or reloading) with an identifier that is unknown, mistyped or past retention | "Start a new game" → SCR-01 |

## Flows

### Flow: US-01 — Start an automated game

```mermaid
flowchart TD
    S1["SCR-01 Game page, no session followed"] -->|"choose X and O strategies, press Start"| D{"Start accepted?"}
    S2A["SCR-02 following session A"] -->|"press Start again (AC-04)"| D
    D -->|"yes: session created and its simulation started (AC-01)"| S2["SCR-02 following the new session"]
    S2 -->|"first confirmed move within 2 s"| NEXT["continues in Flow US-02"]
    D -->|"strategy not offered (AC-02)"| E1["same screen: no session created, the available strategies are listed"]
    D -->|"running-session limit reached (AC-03)"| E2["same screen: too many games running, try again shortly"]
    E1 -->|"pick an offered strategy, press Start"| D
    E2 -->|"wait, press Start"| D
    S2A -.->|"when B starts, A plays on unseen and none of its moves reach the page"| BG["session A finishes on its own"]
```

The demo viewer begins on **SCR-01**, chooses a strategy for X and one for O, and presses Start. If Start is accepted, one press creates the session and starts its simulation (AC-01). The page moves to **SCR-02** and follows the new session straight away, without waiting for the game to finish, and the first confirmed move arrives within 2 seconds. From there the viewer is in Flow US-02. Start can be refused in two ways, and either way no session is created and the viewer stays on the same screen with a message. A strategy that is not on the offered list gets a message naming the available strategies (AC-02). If the running-session limit has been reached, the message says too many games are running and to try again shortly (AC-03). If the viewer is already watching session A on SCR-02 when Start is refused, the page keeps following A. If the viewer presses Start again while A is still running and Start is accepted, the page switches to the new session B. A keeps playing to its end unseen, and no move of either session ever appears in the other (AC-04). An engine that is down at Start does not refuse Start. That case is shown in Flow US-04 (AC-07c).

### Flow: US-02 — Watch the game unfold live

```mermaid
flowchart TD
    S2["SCR-02 following a running session, status: in progress"] --> W{"next update"}
    W -->|"confirmed move (AC-05)"| M["mark appears on the board and a row in the move log: number, player, cell"]
    M --> W
    W -->|"engine declares a win"| WIN["SCR-02 finished: winner and winning line shown, no further updates"]
    W -->|"engine declares a draw"| DRAW["SCR-02 finished: draw shown, no further updates"]
    W -->|"session errored"| ERR["continues in Flow US-04"]
    W -->|"connection drops"| RC["continues in Flow US-03"]
    WIN -->|"press Start"| NEW["new session, Flow US-01"]
    DRAW -->|"press Start"| NEW
```

On **SCR-02** the status reads "in progress". Each confirmed move appears on the board and adds a row to the move log with its number, player and cell, one at a time and in order at about one second per move (AC-05). The page shows only moves the engine has confirmed. The game status shown (in progress, won or draw) is always the engine's, and the session's simulation state (created, running, finished or errored) is shown next to it as a separate value (AC-12). The game ends in one of two ways, within 15 seconds of Start at the default pace. On a win, the page names the winner and the winning line. On a draw, it says so. After either, no further updates arrive. If the session errors, the viewer is in Flow US-04. If the connection drops, the viewer is in Flow US-03. From a finished game the viewer can press Start for a new session (Flow US-01).

### Flow: US-03 — Catch up after reconnecting

```mermaid
flowchart TD
    R1["viewer reloads the page"] --> K{"session in the link known?"}
    R2["connection drops mid-game, the page reconnects"] --> K
    R3["viewer opens the session link in another tab"] --> K
    K -->|"no: unknown or expired"| UNK["continues in Flow US-09"]
    K -->|"yes"| H["SCR-02 shows confirmed moves 1 to N in order, no gaps or duplicates (AC-06)"]
    H --> T{"simulation state"}
    T -->|"running"| LIVE["keeps updating live, Flow US-02"]
    T -->|"finished"| FIN["SCR-02 finished: final board and result, no further updates"]
    T -->|"errored"| ERR["SCR-02 errored: last confirmed board and the same plain-language reason, no further updates"]
```

There are three ways to arrive here: the viewer reloads the page, the connection drops and the page reconnects, or the viewer opens the session's link in another tab. Each one follows the session that is in the page link and never starts its simulation again (AC-18). If that session is known, **SCR-02** first shows every confirmed move from 1 to N in order, with no gaps and no duplicates. What happens next depends on the session's simulation state (AC-06). A running session keeps updating live (Flow US-02). A finished session shows the final board and result, and no further updates arrive. An errored session shows the last confirmed board and the same plain-language reason the viewer would have seen live, and no further updates arrive. If the identifier is unknown or past retention, the viewer is in Flow US-09.

### Flow: US-04 — See failures honestly

```mermaid
flowchart TD
    S1["SCR-01 Game page, no session followed"] -->|"press Start while the engine is down (AC-07c)"| S2E["SCR-02 following the new session, no move yet"]
    S2E -->|"retry budget spent"| UNAV0["SCR-02 errored: the game engine is unavailable, no move shown"]
    S2["SCR-02 following a running session"] --> P{"what happens to the next move"}
    P -->|"engine briefly unreachable, back within the retry budget (AC-08)"| OK["no error shown, the game continues to its result (Flow US-02)"]
    P -->|"engine unreachable beyond the retry budget (AC-07)"| UNAV["SCR-02 errored: the game engine is unavailable, board stays at the last confirmed move"]
    P -->|"engine refuses the move (AC-07b)"| RULE["SCR-02 errored: the broken rule named in plain language, board stays at the last confirmed move"]
    P -->|"engine no longer knows the game (AC-09)"| LOST["SCR-02 errored: the game engine lost this game, board stays at the last confirmed move"]
    UNAV0 --> END["terminal: no further updates, no move made up for a player"]
    UNAV --> END
    RULE --> END
    LOST --> END
    END -->|"press Start"| NEW["new session, Flow US-01"]
```

A failure can begin at Start. If the engine is down when the viewer presses Start on **SCR-01**, Start is still accepted: the session is created and the page follows it on **SCR-02** with no move shown. Once the retry budget is spent, the session ends as errored and the page says live "the game engine is unavailable" (AC-07c). A failure can also hit a running session on SCR-02, in one of four ways. (1) The engine is unreachable only briefly, within the retry budget. The viewer sees no error, the game continues to its result, and no move is missing or doubled (AC-08). (2) The engine stays unreachable past the budget. The session ends as errored and the page says the engine is unavailable (AC-07). (3) The engine refuses the move. The session ends as errored at once and the page names the broken rule in plain language (AC-07b). (4) The engine has lost the game, for example after a restart. The page says "the game engine lost this game", not a generic "not found" (AC-09). In every errored case the board stays at the last confirmed move, no further updates arrive, and no move is made up on a player's behalf. The viewer can press Start for a new session.

### Flow: US-09 — Keep games watch-only

```mermaid
flowchart TD
    O["viewer opens a session link or reloads"] --> K{"identifier known and still retained?"}
    K -->|"yes"| S2["SCR-02 following that session, Flow US-03"]
    K -->|"unknown, mistyped or expired (AC-16)"| S3["SCR-03 session unavailable: one identical message, no other session data"]
    S3 -->|"start a new game"| S1["SCR-01 Game page, no session followed"]
    S2 -->|"viewer clicks a board cell (AC-17)"| NOP["nothing happens: there is no control to place a move"]
    NOP --> S2
```

When the viewer opens a session link or reloads, the page looks up the identifier. A known, still-retained session is followed on **SCR-02**, as in Flow US-03. An identifier that is unknown, mistyped, made up or past retention leads to **SCR-03**. It shows one message that is identical in every case, so it does not reveal whether the session ever existed, and it shows no other session's data. Nothing on any screen lists sessions (AC-16). From SCR-03 the viewer can start a new game, which takes them to **SCR-01**. On SCR-02, clicking a board cell does nothing. The page has no control for placing a move, and the board and move log stay as they are (AC-17).

### Out of scope (backend-only user stories)

- **US-05 — Trust the engine's rulings:** engine rules and authority. The viewer only sees their effect through AC-07b (a refusal ends the session as errored) and AC-12 (the status shown is the engine's).
- **US-06 — Survive timeouts without corruption:** retry idempotency between the services. The only visible effect is AC-08 (no error, no missing or doubled move), shown in Flow US-04.
- **US-07 — Inspect session and game state:** the reviewer fetches session details and engine state over HTTP, not through the page.
- **US-08 — Run and verify in one sitting:** start and test commands. The page part of AC-19 ("Start plays a game to its result") is the happy path of Flow US-01 followed by Flow US-02.

## AC coverage

| AC | Shown by | Notes |
|---|---|---|
| AC-01 | Flow US-01 → `D` yes → `S2` → `NEXT` | First confirmed move within 2 s at the default pace |
| AC-02 | Flow US-01 → `D` "strategy not offered" → `E1` | No session is created; the available strategies are listed |
| AC-03 | Flow US-01 → `D` "running-session limit reached" → `E2` | No session is created; "try again shortly" |
| AC-04 | Flow US-01 → `S2A` "press Start again" → `D` → `S2`; `S2A` ⇢ `BG` | The page switches to B, and A plays on unseen |
| AC-05 | Flow US-02 → `W` "confirmed move" loop → `WIN` / `DRAW` | Move log row: number, player, cell; result within 15 s |
| AC-06 | Flow US-03 → `R1`/`R2`/`R3` → `K` yes → `H` → `T` running / finished / errored | Same session after a reload; the link opens it in another tab |
| AC-07 | Flow US-04 → `P` "beyond the retry budget" → `UNAV` → `END` | Board stays at the last confirmed move |
| AC-07b | Flow US-04 → `P` "engine refuses the move" → `RULE` → `END` | Errored at once; the broken rule is named |
| AC-07c | Flow US-04 → `S1` → `S2E` → `UNAV0` → `END` | Start is still accepted; no move is shown |
| AC-08 | Flow US-04 → `P` "briefly unreachable" → `OK` | No error shown; no move missing or doubled |
| AC-09 | Flow US-04 → `P` "engine no longer knows the game" → `LOST` → `END` | "the game engine lost this game", not "not found" |
| AC-10 | N/A: engine-level rule check with no page step | Its visible effect on a session is AC-07b |
| AC-11 | N/A: engine-level rule check with no page step | A finished session stops moving (Flow US-02 `WIN`/`DRAW`) |
| AC-12 | Flow US-02 → `S2` / `M` (prose) | Only confirmed moves are shown; game status and simulation state are shown separately. How they look is for `screens` |
| AC-13 | N/A: idempotent retry between the services | Its visible effect is AC-08 |
| AC-14 | N/A: move-number ordering between the services | Its visible effect is AC-07b |
| AC-14b | N/A: concurrent submissions inside the engine | No page step |
| AC-15 | N/A: inspection over HTTP, not through the page | US-07 is out of scope here |
| AC-16 | Flow US-09 → `K` "unknown, mistyped or expired" → `S3`; Flow US-03 → `K` no | One identical message; no session list anywhere |
| AC-17 | Flow US-09 → `S2` "clicks a board cell" → `NOP` | Watch-only page with no control to place a move |
| AC-18 | Flow US-03 (prose: reconnecting never starts the simulation again); Platform decisions | The page never asks for a simulation of a session it is only following |
| AC-19 | Flow US-01 happy path → Flow US-02 → `WIN` / `DRAW` | The start and test commands themselves are not UI |
