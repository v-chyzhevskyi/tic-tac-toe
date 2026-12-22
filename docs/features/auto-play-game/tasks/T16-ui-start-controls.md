---
id: T16
title: "Build SCR-01 on the game page: strategy pickers and Start (create, then start)"
layer: "ui"
deps: ["T13"]
blocks: ["T17"]
acs: ["AC-01", "AC-02", "AC-03", "AC-04", "AC-17"]
files_hint: ["session-service/src/main/resources/static/index.html"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 69 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T16 — Build SCR-01 on the game page: strategy pickers and Start (create, then start)

## Place in the sequence

- **Blocked by:** T13 — Serve the session REST API: strategies, create, start and details · **Blocks:** T17 — Build SCR-02 live view: replay, live moves, result and reconnect · **Wave:** 8 (after T13).
- **Lane:** shares `session-service/src/main/resources/static/index.html` with T17 — serialized; shares `session-service/src/main/resources/static/index.html` with T18 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** to choose a strategy for each player and press Start
> **So that** a new session plays a whole game on its own, without any input from me
>
> — `spec.md §4, US-01, verbatim` · full text: [spec.md](../spec.md)

Everything the demo viewer does before watching: pick, press, and see a plain refusal when Start cannot go ahead.

## Inlined context

> **Chosen:** option 1. It needs no new dependency and matches the repo convention. It also keeps the event stream machine-readable, so the same events drive the page, the system test and the live-delay measurement. Option 2 would override that convention, add a template engine and turn the stream into presentation markup, which makes the session-service contract harder to test and to reuse.
>
> — `adr/0002-render-the-game-page-client-side-from-sse-events.md Decision outcome, verbatim` · full text: [0002-render-the-game-page-client-side-from-sse-events.md](../adr/0002-render-the-game-page-client-side-from-sse-events.md)

> - **One page.** No `?session=` → SCR-01. With `?session=<id>` → SCR-02, which turns into SCR-03 if the stream is refused.
> - **The link changes only after Start is accepted** — `history.replaceState` writes `?session=<id>` only after **both** create and start succeed.
> - **Watch-only (AC-17).** `Cell`s are plain elements: not buttons, no click handler, no focus. No control places a move.
> - **Reconnecting never restarts (AC-18).** Following uses only `GET …/events`; on load/reload/reconnect the page never calls `POST …/start`.
> - **Only confirmed moves (AC-12).** Board and `MoveLog` change only on a `move` event; an already-drawn `seq` is ignored.
> - **Two status lines (AC-12):** **Game:** `In progress` / `X won` / `O won` / `Draw` and **Simulation:** `created` / `running` / `finished` / `errored`.
> - **Terminal events close the stream** (`eventSource.close()`). **Coordinates in the log are 1-based.** `MoveLog` is an `<ol aria-live="polite">`, `Notice` has `role="alert"`.
>
> — `screens.md §Screens, rules that hold on every screen, abridged` · full text: [screens.md](../screens.md)

> loading — `GET /api/v1/strategies` in flight, pickers + Start disabled, "Loading strategies…" · default — pickers filled, preselected X = `rule-based`, O = `random` when offered, "Choose a strategy for X and O, then press Start." · starting — create then start in flight, Start disabled "Starting…", "Simulation: created" once create answers; on 202 → SCR-02 · error unknown strategy — `Notice` shows the Problem `detail`, pickers refilled from `availableStrategies` · error limit reached — `Notice` "Too many games are running. Try again shortly." · error couldn't start — "Couldn't start the game." + Problem `detail`; if `GET /strategies` fails, same `Notice` and Start stays disabled.
>
> — `screens.md §SCR-01, states, abridged` · full text: [screens.md](../screens.md)

> Start while following A: on 202 close A's stream, write `?session=<B>`, clear board and log, connect to B; A plays on unseen. Refused: `Notice` under Start, page **keeps following A**, link unchanged.
>
> — `screens.md §SCR-02, starting + error — start refused, abridged` · full text: [screens.md](../screens.md)

**Reuse (no design system yet):** existing scaffold primitives `Board` (`.board`), `Cell` (`.cell`), `Button` (`button`), `StatusLine` (`#status`) and the CSS tokens in `index.html`; new only where none fits — `StrategyPicker` (labelled `<select>`), `Notice` (`role="alert"`, error/info), `Cell--win`, `MoveLog` (`<ol>`). Keep the Start button label **"Start Simulation"**: the scaffold uses it, the assignment names it, and the CI Docker job greps for it (`screens.md` wireframes abbreviate it to "Start").

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

- `GET /api/v1/strategies` → `{strategies: [...]}`.
- `POST /api/v1/sessions` `{strategyX, strategyO}` → `201 SessionDetails` (state CREATED) · `422 session.unknown_strategy` (+`availableStrategies`) · `422 session.limit_reached` · `400`.
- `POST /api/v1/sessions/{id}/start` → `202 SessionDetails` (state RUNNING) · `404` · `409`.
- Errors are `application/problem+json`; show `detail`.

— `contracts/openapi.yaml, operationIds listStrategies/createSession/startSimulation, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-01 (US-01) — happy path

> **Given** a demo viewer on the game page has chosen the rule-based strategy for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** the system creates a new session with those strategies and starts its simulation straight away (creating a session and starting its simulation are two distinct steps; Start performs both), the page starts following that session without waiting for the game to finish, and, at the default pace, the first confirmed move appears within 2 seconds
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

### AC-02 (US-01) — error

> **Given** a demo viewer asks to start a session with a strategy that is not one of the offered strategies
> **When** the demo viewer presses Start
> **Then** the system creates no session and tells the demo viewer which strategies are available
>
> — `spec.md §5, AC-02, verbatim` · full text: [spec.md](../spec.md)

### AC-03 (US-01) — domain invariant: running-session limit

> **Given** the number of running sessions has reached the running-session limit
> **When** a demo viewer presses Start
> **Then** the system creates no session and tells the demo viewer that too many games are running and to try again shortly
>
> — `spec.md §5, AC-03, verbatim` · full text: [spec.md](../spec.md)

### AC-04 (US-01) — domain invariant: sessions are independent

> **Given** session A is still running for a demo viewer
> **When** the demo viewer presses Start again
> **Then** an independent session B starts and the page follows it, session A plays its game to the end on its own, and no move of one session ever appears in the other
>
> — `spec.md §5, AC-04, verbatim` · full text: [spec.md](../spec.md)

### AC-17 (US-09) — authorization

> **Given** a session is running
> **When** anyone other than that session's automated players tries, through the game page or the session, to place a move in that session
> **Then** the system refuses, the board and move log are unchanged, and the game page offers no control for placing a move
>
> — `spec.md §5, AC-17, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `StrategyPicker` ×2 filled from `GET /api/v1/strategies`, with the preselection rule — `session-service/src/main/resources/static/index.html`
- [ ] Start: create → start, button states, `history.replaceState` only after `202`
- [ ] `Notice` component (error/info) for the three refusal texts; keep the followed session on refusal
- [ ] Hand-off hook for T17: after `202`, call the "follow session" entry point (a stub here, filled by T17)
- [ ] Cells stay non-interactive; no move control anywhere

## Edge cases

| Case | Behaviour |
|---|---|
| `GET /strategies` fails | Notice "Couldn't start the game.", Start disabled |
| Create succeeds, start fails | Notice, link **not** written, page stays on SCR-01 (or keeps following A) |
| Double-click Start | Second click ignored while "Starting…" |
| Preselected strategy not offered | First catalog entry |

## Definition of Done

- [ ] With ./run.sh, the page loads the strategies, Start creates and starts a session and writes ?session=<id> only after both succeed, unknown-strategy and limit refusals show their Notice and keep the page (and any followed session) as it was, and no cell is clickable or focusable.
- [ ] Each SCR-01 state reproduced by hand with `./run.sh` (limit refusal via a temporary low `simulation.session-limit`)
- [ ] CI Docker job's "Start Simulation" grep still passes
- [ ] Automated UI checks: whatever tier `/sdd:plan-tests` chooses (SAD §11 risk) — not invented here
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
