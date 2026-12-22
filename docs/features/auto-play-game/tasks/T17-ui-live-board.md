---
id: T17
title: "Build SCR-02 live view: replay, live moves, result and reconnect"
layer: "ui"
deps: ["T14", "T16"]
blocks: ["T18"]
acs: ["AC-05", "AC-06", "AC-12"]
files_hint: ["session-service/src/main/resources/static/index.html"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 58 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T17 — Build SCR-02 live view: replay, live moves, result and reconnect

## Place in the sequence

- **Blocked by:** T14 — Stream a session's moves over SSE with Last-Event-ID replay, T16 — Build SCR-01 on the game page: strategy pickers and Start (create, then start) · **Blocks:** T18 — Show errored sessions and SCR-03 (session unavailable) on the game page · **Wave:** 9 (after T14, T16).
- **Lane:** shares `session-service/src/main/resources/static/index.html` with T16 — serialized; shares `session-service/src/main/resources/static/index.html` with T18 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** each confirmed move to appear on the board one at a time at a watchable pace, with a move log and the current status
> **So that** I can follow the game to its win or draw
>
> — `spec.md §4, US-02, verbatim` · full text: [spec.md](../spec.md)

> **As a** demo viewer
> **I want** a reload or dropped connection to show me every confirmed move so far and then keep updating
> **So that** my board never disagrees with the real game
>
> — `spec.md §4, US-03, verbatim` · full text: [spec.md](../spec.md)

The live board itself: confirmed moves only, two separate status lines, a highlighted result, and a reload that never disagrees with the game.

## Inlined context

> - **One page.** No `?session=` → SCR-01. With `?session=<id>` → SCR-02, which turns into SCR-03 if the stream is refused.
> - **The link changes only after Start is accepted** — `history.replaceState` writes `?session=<id>` only after **both** create and start succeed.
> - **Watch-only (AC-17).** `Cell`s are plain elements: not buttons, no click handler, no focus. No control places a move.
> - **Reconnecting never restarts (AC-18).** Following uses only `GET …/events`; on load/reload/reconnect the page never calls `POST …/start`.
> - **Only confirmed moves (AC-12).** Board and `MoveLog` change only on a `move` event; an already-drawn `seq` is ignored.
> - **Two status lines (AC-12):** **Game:** `In progress` / `X won` / `O won` / `Draw` and **Simulation:** `created` / `running` / `finished` / `errored`.
> - **Terminal events close the stream** (`eventSource.close()`). **Coordinates in the log are 1-based.** `MoveLog` is an `<ol aria-live="polite">`, `Notice` has `role="alert"`.
>
> — `screens.md §Screens, rules that hold on every screen, abridged` · full text: [screens.md](../screens.md)

> loading (connecting) — `EventSource` opening, "Connecting…"; `404` before open (`onerror`, `readyState = CLOSED`) → SCR-03 (T18) · empty — open, running, no move yet: `MoveLog` "Waiting for the first move…", Game: In progress · Simulation: running · default (live) — each `move` puts X/O in its cell and appends "#N X → row r, col c" in `seq` order, already-drawn `seq` ignored · reconnecting — `onerror` with `readyState = CONNECTING`: board/log unchanged, third line "Connection lost — reconnecting…"; on reopen the replay after `Last-Event-ID` fills the gap · success won — `winningLine` cells get `Cell--win`, Game: "X won"/"O won" · Simulation: finished, stream closed · success draw — Game: Draw · Simulation: finished.
>
> — `screens.md §SCR-02, states, abridged` · full text: [screens.md](../screens.md)

> 4. **The client must call `eventSource.close()` on `finished` or `errored`.** `EventSource` otherwise
>    reconnects automatically after the server closes. The reconnect would be harmless, because it gets the
>
> — `contracts/events.md §Stream lifecycle, client close, verbatim` · full text: [events.md](../contracts/events.md)

**Reuse (no design system yet):** existing scaffold primitives `Board` (`.board`), `Cell` (`.cell`), `Button` (`button`), `StatusLine` (`#status`) and the CSS tokens in `index.html`; new only where none fits — `StrategyPicker` (labelled `<select>`), `Notice` (`role="alert"`, error/info), `Cell--win`, `MoveLog` (`<ol>`). Keep the Start button label **"Start Simulation"**: the scaffold uses it, the assignment names it, and the CI Docker job greps for it (`screens.md` wireframes abbreviate it to "Start").

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

- `new EventSource('/api/v1/sessions/' + id + '/events')`; the browser sends `Last-Event-ID` itself on reconnect.
- `move` (`id` = seq): `{seq, player, cell {row, col} 0-based, gameStatus, confirmedAt}` · `finished`: `{gameStatus WON|DRAW, winner|null, winningLine|null}` · `errored` → T18.

— `contracts/events.md §Event: move / finished, abridged` · full text: [events.md](../contracts/events.md)

## Acceptance criteria

### AC-05 (US-02) — happy path

> **Given** a demo viewer is following a running session
> **When** the automated players play the game out
> **Then** each confirmed move appears on the board and in the move log in order (move number, player, cell), the status reads "in progress" until the end, and the game ends with either a win (naming the winner and the winning line) or a draw, within 15 seconds of pressing Start at the default pace
>
> — `spec.md §5, AC-05, verbatim` · full text: [spec.md](../spec.md)

### AC-06 (US-03) — happy path

> **Given** a session has confirmed moves 1 to N and a demo viewer reloads the page or reconnects
> **When** the page reconnects to that session
> **Then** the board and the move log show confirmed moves 1 to N in order with no gaps or duplicates and then continue live; if the session has already finished, the demo viewer sees the final board and result and no further updates arrive; if the session has errored, the demo viewer sees the last confirmed board and the same plain-language error reason, and no further updates arrive. A reload keeps following the same session, and the session's page link opens the same session in another tab
>
> — `spec.md §5, AC-06, verbatim` · full text: [spec.md](../spec.md)

### AC-12 (US-05) — cross-context

> **Given** a session is playing its game through the engine
> **When** a move is proposed by an automated player's strategy
> **Then** the session records and shows the move only after the engine confirms it, the game status shown (in progress / won / draw) always equals the engine's game status, the session's simulation state (created / running / finished / errored) is shown separately and for an errored session may legitimately differ from the game status, and once the engine declares a win or draw the session finishes and makes no further moves
>
> — `spec.md §5, AC-12, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] Follow-session entry point (used by T16 after Start and on load with `?session=`) opening the `EventSource` — `session-service/src/main/resources/static/index.html`
- [ ] Render `move`: cell mark, `MoveLog` row (1-based coordinates), dedupe by `seq`
- [ ] Two `StatusLine`s (Game / Simulation) + the reconnecting line; `Cell--win` style
- [ ] `finished`: result + highlight + `eventSource.close()`
- [ ] On load with `?session=`, follow without ever calling start

## Edge cases

| Case | Behaviour |
|---|---|
| Replay delivers a `seq` already drawn | Ignored |
| Reload after the game ended | Final board, result, no further updates |
| Connection drops mid-game | Reconnecting line; board kept; gap filled on reopen |
| Game status vs simulation state | Shown separately, never merged |

## Definition of Done

- [ ] With ./run.sh, a started game fills the board and move log move by move with both status lines, highlights the winning line or shows Draw, closes the stream on the terminal event, and a reload mid-game or after the end shows moves 1..N with no gaps or duplicates.
- [ ] Each SCR-02 live/success/reconnect state reproduced by hand with `./run.sh` (reconnect: restart nothing, drop the tab's network briefly)
- [ ] Automated UI checks: the tier `/sdd:plan-tests` chooses
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
