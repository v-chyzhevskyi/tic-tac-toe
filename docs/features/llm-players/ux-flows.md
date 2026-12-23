---
status: draft
feature_size: "M"
updated_at: "2026-12-23"
---

# UX flows — llm-players

> User flows for every UI-touching §4 user story, produced by `ux-flows` (after `clarify`, before
> `design`) and read by `design` (evidence for the target-surface + UI-architecture decisions),
> `sequences` (UI-driven flows align on SCR ids), `screens` (details every inventory row) and
> `plan-tests` (the e2e-through-UI paths). **Always markdown + mermaid `flowchart`**, whatever the
> design tool — this artifact is flow-altitude, not visual design.

## Platform decisions

- **Posture:** desktop-first, the same as auto-play-game. There is still no `docs/design-system.md`, so this is a code-mode assumption: the hiring reviewer opens the page in a desktop browser on a laptop. The page has to work in a narrow window, but nothing is tuned for phones.
- **Still one page, no navigation.** This feature adds states to the existing game page and no new page. The screen ids are the ones from [auto-play-game's inventory](../auto-play-game/ux-flows.md#screen-inventory), so the two features name the same views the same way.
- **The language model choice belongs to the strategy choice.** A language model can be chosen for a player only while that player's strategy is "model". The list holds only the operator's offered models, in the operator's order, with the default pre-selected. There is no free-text model name and no key field on the page (§3, AC-03, AC-19).
- **Any pairing is allowed.** Strategies are chosen for each player independently, so rule-based against model is allowed as well as the two pairings the demo is built around (§1).
- **Model availability is known when the page opens.** Whether a key is configured, and which models are offered, decides what SCR-01 shows before anything is pressed. The key itself is not checked at that point (§3). How the page learns this is left to `design`.
- **A thinking player is always visible.** While a model player's move is awaited, SCR-02 shows that this player is thinking, so the board never looks stuck (US-02, §6 First sign of life).
- **Every move shows its origin, in every session.** The move log shows "strategy", "model" or "fallback" on every row, in model sessions and others alike (AC-04, AC-12).
- **Design input, not decided here:** how the page learns about model availability and the offered list; how the "thinking" state reaches the page (a new kind of update or one derived from the existing ones); how the move origin is carried in move updates and session details.

## Screen inventory

| ID | Screen | Purpose | Entry | Exit |
|---|---|---|---|---|
| SCR-01 | Game page, no session followed | Choose a strategy for X and for O, plus a language model for each model player from the offered list, and press Start. Without a key, the model strategy is shown as unavailable with its reason | Opening the page without a session in its link; "start a new game" from SCR-03 (auto-play-game) | Start accepted → SCR-02; Start refused → stays on SCR-01 with a message |
| SCR-02 | Game page, following a session | Watch one session live: board, move log with each move's origin, the "thinking" state of a model player, game status and simulation state. The strategy and language model choices stay available for a new Start | Start accepted (from SCR-01 or SCR-02); reload or reconnect; opening a link to a known session | Start accepted again → SCR-02 following the new session; Start refused → stays on SCR-02 following the same session, with a message; otherwise none (the result or error view is terminal) |

SCR-03 (session unavailable) is unchanged by this feature and is not visited by the flows below.

## Flows

### Flow: US-01 — Choose a model player

```mermaid
flowchart TD
    S1["SCR-01 Game page, no session followed"] --> K{"model provider key configured?"}
    K -->|"no (AC-13)"| NOKEY["continues in Flow US-05"]
    K -->|"yes"| CH["choose a strategy for X and for O"]
    CH -->|"model chosen for a player"| LIST["offered language models listed for that player, in the operator's order, default pre-selected (AC-19)"]
    LIST -->|"keep the default or pick another offered model"| ST["press Start"]
    CH -->|"no model player"| ST
    ST --> D{"Start accepted?"}
    D -->|"yes (AC-01)"| S2["SCR-02 following the new session: each model player's language model named, the first model player shown as thinking"]
    S2 --> NEXT["continues in Flow US-02"]
    D -->|"language model not offered or missing (AC-03)"| E1["same screen: no session created, the offered language models are listed"]
    D -->|"model-session limit reached (AC-14)"| LIM["continues in Flow US-06"]
    E1 -->|"pick an offered model, press Start"| D
    S2 -->|"model against model: each player's moves come only from its own language model (AC-02)"| END["game ends with a win or a draw, shown as before"]
```

The demo viewer begins on **SCR-01**. If the operator has set no model provider key, the viewer is in Flow US-05. Otherwise the viewer chooses a strategy for X and one for O. Any pairing is allowed, rule-based against model included. As soon as a player's strategy is "model", the page lists the operator's offered language models for that player, in the operator's order, with the default pre-selected (AC-19). The viewer keeps the default or picks another offered model, and presses Start. If Start is accepted, the page moves to **SCR-02** and follows the new session. It names the language model chosen for each model player and shows the first model player as thinking until its move is confirmed (AC-01). From there the viewer is in Flow US-02. In a model-against-model game, each player's moves are asked only of its own language model, and the game ends with a win or a draw shown as before (AC-02). Start can be refused in two new ways, and either way no session is created and the viewer stays on the same screen. A language model that is not offered, or a model player with no language model, gets a message listing the offered models (AC-03). The page itself always sends an offered model because the default is pre-selected, so this branch is mostly reached by requests made outside the page. If the model-session limit is reached, the viewer is in Flow US-06. The refusals from auto-play-game (strategy not offered, running-session limit) still apply as before.

### Flow: US-02 — Watch where each move came from

```mermaid
flowchart TD
    S2["SCR-02 following a running session"] --> W{"whose turn"}
    W -->|"a model player"| TH["that player shown as thinking within 500 ms of the previous confirmed move or of Start (AC-17)"]
    TH -->|"move chosen, then the pause before it is the pace minus the thinking time (AC-17)"| CF["move confirmed"]
    W -->|"a random or rule-based player"| PACE["the usual pace, as before"]
    PACE --> CF
    CF --> O{"move origin shown in the move log row (AC-04)"}
    O -->|"strategy"| ROW["row: number, player, cell, origin"]
    O -->|"model, with attempts and thinking time"| ROW
    O -->|"fallback, with attempts, thinking time and one plain reason"| ROW
    ROW -->|"next move"| W
    ROW -->|"win or draw"| FIN["SCR-02 finished: result shown, every row keeps its origin"]
    S2 -->|"reload, reconnect or open the link in another tab (AC-12)"| RL["SCR-02 shows confirmed moves 1 to N with the same origins, attempts and thinking times as shown live"]
    RL --> W
```

On **SCR-02**, the next update depends on whose turn it is. When it is a model player's turn, the page shows that player as thinking within 500 ms of the previous confirmed move, or of Start for the first move. The language model is asked at that same moment. Once the move is chosen, the pause before it is sent is the pace minus the thinking time already spent, so a slow model never adds a full extra pace (AC-17). Random and rule-based moves keep the usual pace. Each confirmed move adds a row to the move log with its number, player, cell and origin (AC-04). The origin is "strategy" for random and rule-based moves, in every session including ones without a model player. It is "model" for a cell the language model chose, with the attempts it took and the thinking time. It is "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason. How a move ends up "model" or "fallback" is shown in Flow US-03. The game ends with a win or a draw as before, and every row keeps its origin. If the viewer reloads, reconnects or opens the session's link in another tab, SCR-02 shows confirmed moves 1 to N with the same origins, attempts and thinking times as were shown live. No move is missing its origin, and a move whose confirmation was retried shows its origin once (AC-12). Then the page continues live.

### Flow: US-03 — Finish the game despite bad answers

```mermaid
flowchart TD
    TH["SCR-02 model player shown as thinking"] --> A{"what the model strategy gets back"}
    A -->|"a usable answer: exactly one empty cell, in the form asked (AC-05, AC-06)"| MM["proposed move with origin model"]
    A -->|"an unusable answer: occupied cell, outside the board, several cells, free text (AC-05, AC-06)"| B{"thinking budget left?"}
    A -->|"provider temporarily unavailable: no answer in time, overloaded, rate-limited, internal failure (AC-08)"| B
    B -->|"yes: ask again at once, with the reason for an unusable answer, no error shown"| TH
    B -->|"no: attempts or time used up (AC-07)"| FB["proposed move with origin fallback: a random empty cell, with one reason"]
    TH -->|"time runs out while an answer is still awaited (AC-07)"| FB
    MM --> EN{"engine rules on the move"}
    FB --> EN
    EN -->|"confirmed"| ROW["move log row with its origin, Flow US-02"]
    EN -->|"refused or unreachable beyond the retry budget (AC-11)"| ERR["SCR-02 errored exactly as for any other strategy, no second chance and no fallback for that move"]
```

While a model player is shown as thinking on **SCR-02**, the model strategy can get three kinds of result for each attempt. A usable answer names exactly one empty cell, in the form it was asked for. Only leading and trailing whitespace is trimmed, and nothing is guessed out of free text. That cell becomes a proposed move with origin "model" (AC-05, AC-06). An unusable answer (an occupied cell, a cell outside the board, several cells or free text) uses up one attempt, and so does a temporary provider failure (no answer in time, overloaded, rate-limited or an internal failure, AC-08). If the thinking budget still has attempts and time left, the model is asked again at once. After an unusable answer, the reason it was unusable is included. The viewer sees no error, only the thinking state continuing. When the attempts or the time run out, including while an answer is still on its way, the strategy picks a random empty cell itself. That fallback move carries one plain reason: "no answer in time" if the time ran out while waiting, otherwise the cause of the last failed attempt (AC-07, AC-04). Any later answer to that move is ignored. Either kind of proposed move then goes to the engine. If the engine confirms it, it appears as a move log row with its origin (Flow US-02). If the engine refuses it, or cannot be reached beyond the retry budget, the session ends as errored exactly as for any other strategy. The model is not asked again for that move, and no fallback move replaces the refused one (AC-11, and auto-play-game Flow US-04).

### Flow: US-04 — Be told when the provider refuses

```mermaid
flowchart TD
    TH["SCR-02 model player shown as thinking"] --> P{"provider answer for this player"}
    P -->|"key refused, credit exhausted, or model not available to this key (AC-09)"| PERM["SCR-02 errored: which of the three it was, named live, board stays at the last confirmed move"]
    P -->|"any other provider failure, or the model strategy itself fails (AC-10b)"| OTHER["SCR-02 errored: the model provider failed unexpectedly, or the model strategy failed, board stays at the last confirmed move"]
    P -->|"a temporary failure or an unusable answer"| RETRY["continues in Flow US-03"]
    PERM --> END["terminal: no fallback move, no further updates, the reason names the model provider and never the engine (AC-10)"]
    OTHER --> END
    END -->|"reload or open the link (AC-10, AC-12)"| SAME["SCR-02 errored: the same reason as shown live"]
    END -->|"press Start"| NEW["new session, Flow US-01"]
    S2["SCR-02 following a session with a model player"] -->|"the engine fails in the same session"| ENG["reported as an engine failure, as in auto-play-game Flow US-04 (AC-10)"]
```

While a model player is shown as thinking on **SCR-02**, the provider can refuse permanently: the key is refused, the credit is exhausted, or the chosen language model is not available to this key. Then no fallback move is made. The session ends as errored at once, the page says live which of the three it was (for example "the model provider refused the key"), and the board stays at the last confirmed move (AC-09). Any other provider failure that is neither temporary nor one of those three, or an unexpected failure of the model strategy itself, also ends the session as errored at once, with the system's own wording: "the model provider failed unexpectedly" or "the model strategy failed" (AC-10b). A temporary failure or an unusable answer is not this flow, it is Flow US-03. In every errored case here no further updates arrive, and the reason names the model provider or the model strategy, never the engine (AC-10). Every reason is the system's own plain wording and never the provider's text (AC-16). A reload or the session's link shows the same reason. If the engine fails in the same session, that is still reported as an engine failure, exactly as in auto-play-game Flow US-04. From an errored session the viewer can press Start for a new session.

### Flow: US-05 — Run without a key

```mermaid
flowchart TD
    O["viewer opens the game page, no model provider key configured"] --> S1["SCR-01: model strategy shown as unavailable, reason: no model provider key is configured, no language model list (AC-13)"]
    S1 -->|"choose random or rule-based for X and O, press Start"| PLAY["session starts and plays as before, auto-play-game Flow US-01 and US-02"]
    PLAY --> ROW["move log rows show origin strategy (AC-04)"]
    S1 -->|"a request for a model session made outside the page"| REF["refused with the same reason, no session created (AC-13)"]
```

When no model provider key is configured and the viewer opens the game page, **SCR-01** shows the model strategy as unavailable, with the reason "no model provider key is configured", and offers no language model list (AC-13). The viewer can still choose random or rule-based for both players and press Start, and the game starts and plays exactly as before (auto-play-game Flows US-01 and US-02). The only difference is that its move log rows now show the origin "strategy" (AC-04). A request for a session with the model strategy made outside the page is refused with the same reason, and no session is created. The page itself cannot make that request, because the model strategy cannot be chosen.

### Flow: US-06 — Keep spend bounded

```mermaid
flowchart TD
    S["SCR-01 or SCR-02: press Start"] --> M{"a model player chosen?"}
    M -->|"no"| RUN["only the running-session limit applies, as in auto-play-game (AC-03 there)"]
    M -->|"yes"| L{"model-session limit reached? 5 by default, the operator may only lower it"}
    L -->|"no"| OK["Start continues, Flow US-01"]
    L -->|"yes (AC-14)"| MSG["same screen: no session created, too many games with a language model are running, try again shortly"]
    MSG -->|"wait, press Start"| L
```

When the viewer presses Start on **SCR-01**, or on **SCR-02** while watching another game, the page checks whether a model player is chosen. Without a model player, only the running-session limit from auto-play-game applies. With a model player, the model-session limit applies too (5 by default, and the operator can only lower it). If the limit has been reached, no session is created. The viewer stays on the same screen, and on SCR-02 the page keeps following the current session. A message says that too many games with a language model are running and to try again shortly (AC-14). Once a model game finishes or errors, the viewer can press Start again.

### Out of scope (backend-only user stories)

- **US-07 — Keep the key private:** a property of every output, not a page step. Its page part (no key, no raw model answer and no provider text anywhere on the page, AC-16) is the wording rule stated in Flows US-03 and US-04.
- **US-08 — Engine stays the only authority:** engine rules. The viewer sees its effect only through AC-11 (a refused model or fallback move ends the session as errored), shown in Flow US-03.
- **US-09 — Verify failure handling without a key:** tests run by the hiring reviewer, with no page step.
- **US-10 — Offer models with my own key:** the operator sets the key and the offered list in configuration, not on the page. The page effect (AC-19: exactly those models, in that order, default pre-selected) is shown in Flow US-01.

## AC coverage

| AC | Shown by | Notes |
|---|---|---|
| AC-01 | Flow US-01 → `D` yes → `S2` | The chosen language model is named; the first model player is shown as thinking |
| AC-02 | Flow US-01 → `S2` "model against model" → `END` | Each player's moves come only from its own language model |
| AC-03 | Flow US-01 → `D` "language model not offered or missing" → `E1` | Offered models listed; mostly reachable by requests from outside the page. A model named for a non-model player is refused the same way (prose) |
| AC-04 | Flow US-02 → `O` → `ROW`; Flow US-03 → `FB` (reason rule); Flow US-05 → `ROW` | Origin on every row in every session; one reason per fallback move |
| AC-05 | Flow US-03 → `A` unusable → `B` yes → `TH` → `A` usable → `MM` | Asked again with the reason; no error shown |
| AC-06 | Flow US-03 → `A` usable / unusable labels; prose | Only whitespace is trimmed; nothing is guessed out of free text |
| AC-07 | Flow US-03 → `B` no → `FB`; `TH` "time runs out while awaited" → `FB` | Later answers are ignored |
| AC-08 | Flow US-03 → `A` "provider temporarily unavailable" → `B` | One attempt used, asked again at once, no error shown |
| AC-09 | Flow US-04 → `P` permanent → `PERM` → `END` | No fallback; which of the three is named live |
| AC-10 | Flow US-04 → `END`, `SAME`, `ENG` | The reason names the provider, never the engine; engine failures keep their own wording |
| AC-10b | Flow US-04 → `P` "any other provider failure" → `OTHER` → `END` | Errored at once in the system's own wording |
| AC-11 | Flow US-03 → `EN` "refused or unreachable" → `ERR` | No second chance and no fallback for a refused move |
| AC-12 | Flow US-02 → `S2` reload → `RL`; Flow US-04 → `SAME` | Same origins, attempts and thinking times after a reload |
| AC-13 | Flow US-05 → `S1`, `REF` | Model strategy unavailable with its reason; non-model sessions play as before |
| AC-14 | Flow US-06 → `L` yes → `MSG` | Starts without a model player are not affected |
| AC-15 | N/A: a check on what reaches the provider, with no page step | Its page part, an offered-only list, is AC-19 in Flow US-01 |
| AC-16 | Flows US-03 and US-04 (prose: every reason is the system's own wording) | The rest (logs, session details) has no page step |
| AC-17 | Flow US-02 → `TH` → `CF` | Thinking shown within 500 ms; pause = pace minus thinking time |
| AC-18 | N/A: the test command, with no page step | — |
| AC-19 | Flow US-01 → `CH` → `LIST` | Exactly the operator's models, in order, default pre-selected |
