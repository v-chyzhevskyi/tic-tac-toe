---
id: T18
title: "Show errored sessions and SCR-03 (session unavailable) on the game page"
layer: "ui"
deps: ["T17"]
blocks: []
acs: ["AC-07", "AC-07b", "AC-07c", "AC-09", "AC-16"]
files_hint: ["session-service/src/main/resources/static/index.html"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # 60 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T18 — Show errored sessions and SCR-03 (session unavailable) on the game page

## Place in the sequence

- **Blocked by:** T17 — Build SCR-02 live view: replay, live moves, result and reconnect · **Blocks:** nothing · **Wave:** 10 (after T17).
- **Lane:** shares `session-service/src/main/resources/static/index.html` with T16 — serialized; shares `session-service/src/main/resources/static/index.html` with T17 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** a plain-language error when the game cannot continue
> **So that** I never watch a stuck board or a move made up on a player's behalf
>
> — `spec.md §4, US-04, verbatim` · full text: [spec.md](../spec.md)

> **As a** hiring reviewer
> **I want** no one but a session's automated players to be able to change its game through the game page or the session, and sessions to be impossible to discover without their identifier
> **So that** "played automatically by the services" actually holds
>
> — `spec.md §4, US-09, verbatim` · full text: [spec.md](../spec.md)

The honest failure screens: a named reason live, a frozen board, and a session-unavailable page that reveals nothing.

## Inlined context

> error engine unavailable — `errored` `kind = ENGINE_UNAVAILABLE`: `Notice` "The game engine is unavailable.", board at the last confirmed move (empty for AC-07c), Game: In progress · Simulation: errored, stream closed · error game lost — `kind = GAME_LOST`: "The game engine lost this game.", never "not found" · error rule refused — `kind = RULE_REFUSED`: `Notice` shows `message` (the engine's `detail`).
>
> — `screens.md §SCR-02, error states, abridged` · full text: [screens.md](../screens.md)

> | default (error) | Unknown, mistyped, made-up or retention-expired id (AC-16, Critical flow 3 alt, Flow US-09). `Notice` reads exactly **"This game can't be shown. It may have expired, or the link may be wrong."**, the same text in every case. It does not echo the id and shows no board, moves or other session data. `Button` "Start a new game" removes `?session=` from the link (`history.replaceState`) and shows SCR-01 (`loading`) | `NEW: Notice` (info), `Button` "Start a new game" | wireframe H |
>
> — `screens.md §SCR-03, default (error), verbatim` · full text: [screens.md](../screens.md)

**Reuse (no design system yet):** existing scaffold primitives `Board` (`.board`), `Cell` (`.cell`), `Button` (`button`), `StatusLine` (`#status`) and the CSS tokens in `index.html`; new only where none fits — `StrategyPicker` (labelled `<select>`), `Notice` (`role="alert"`, error/info), `Cell--win`, `MoveLog` (`<ol>`). Keep the Start button label **"Start Simulation"**: the scaffold uses it, the assignment names it, and the CI Docker job greps for it (`screens.md` wireframes abbreviate it to "Start").

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

- `errored` (no id): `{kind ENGINE_UNAVAILABLE|GAME_LOST|RULE_REFUSED, message, rule|null}` → show `message`, close the stream.
- Unknown session: `404 session.not_found` before the stream opens → `EventSource.onerror` with `readyState = CLOSED` → SCR-03.

— `contracts/events.md §Event: errored + §Channel, abridged` · full text: [events.md](../contracts/events.md)

## Acceptance criteria

### AC-07 (US-04) — error

> **Given** a session is running and the engine stays unreachable beyond the per-move retry budget (§6 Retry tolerance)
> **When** the session cannot get its next move confirmed
> **Then** the session ends as errored, the demo viewer sees a plain-language reason live, the board stays at the last confirmed move, and no move is made up on a player's behalf
>
> — `spec.md §5, AC-07, verbatim` · full text: [spec.md](../spec.md)

### AC-07b (US-04) — error: the engine refuses a move

> **Given** a session is running
> **When** the engine refuses the session's move under a game rule or a move-number rule
> **Then** the session ends as errored at once (no retry), the demo viewer sees the broken rule named in plain language live, the board stays at the last confirmed move, and the strategy is never asked for a different move under the same move number; a failure of the engine itself (no connection, no answer in time, an internal engine failure) is not a refusal and is retried within the retry budget (AC-07, AC-08)
>
> — `spec.md §5, AC-07b, verbatim` · full text: [spec.md](../spec.md)

### AC-07c (US-04) — error: engine unavailable at Start

> **Given** the engine is unreachable
> **When** a demo viewer presses Start
> **Then** the session is still created and its simulation started straight away and the page follows it; once the retry budget is spent the session ends as errored and the demo viewer is told live "the game engine is unavailable", with no move shown
>
> — `spec.md §5, AC-07c, verbatim` · full text: [spec.md](../spec.md)

### AC-09 (US-04) — cross-context

> **Given** a session is running and the engine no longer knows that session's game (for example, it restarted and lost its in-memory state)
> **When** the session submits its next move
> **Then** the session ends as errored and the demo viewer is told "the game engine lost this game" — not a generic "not found"
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

### AC-16 (US-09) — authorization

> **Given** a hiring reviewer or demo viewer does not know a session's identifier
> **When** they address a session in any way — asking for its details, following it live, or starting its simulation — using an unknown or mistyped identifier
> **Then** the response for an unknown, made-up, or retention-expired identifier is identical, reveals neither whether such a session ever existed nor any other session's data, and the system offers no way to list sessions
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `errored` handler: `Notice` with `message`, Simulation: errored, Game unchanged, `eventSource.close()` — `session-service/src/main/resources/static/index.html`
- [ ] SCR-03 view on `onerror` + `CLOSED` before any event: exact text, no board, no id; "Start a new game" clears `?session=` and shows SCR-01 loading

## Edge cases

| Case | Behaviour |
|---|---|
| Errored with 0 moves (engine down at Start) | Empty board, "The game engine is unavailable." (AC-07c) |
| Reload an errored session | Last confirmed board + the same reason (AC-06, replayed by the server) |
| `onerror` with `CONNECTING` | Reconnecting (T17), **not** SCR-03 |
| Unknown vs expired vs mistyped id | The same SCR-03 text |

## Definition of Done

- [ ] With ./run.sh, stopping the engine mid-game shows "The game engine is unavailable." with the board frozen at the last confirmed move, an engine restart mid-game shows "The game engine lost this game.", and a made-up ?session= id shows the exact SCR-03 text with no id echoed and a working "Start a new game".
- [ ] Each error state and SCR-03 reproduced by hand with `./run.sh`
- [ ] Automated UI checks: the tier `/sdd:plan-tests` chooses
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
