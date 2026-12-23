---
id: T18
title: "Page SCR-02: OriginTag on every row, the derived thinking row, the Players line, details-on-follow and the provider errored notices"
layer: "ui"
deps: ["T17"]
blocks: ["T20"]
acs: ["AC-02", "AC-04", "AC-09", "AC-10", "AC-10b", "AC-12", "AC-17"]
files_hint: ["session-service/src/main/resources/static/index.html", "session-service/src/test/java/com/tictactoe/session/page/PageTestBase.java", "session-service/src/test/java/com/tictactoe/session/page/ScriptedSessionServer.java", "session-service/src/test/java/com/tictactoe/session/page/LiveViewPageTest.java", "session-service/src/test/java/com/tictactoe/session/page/ErrorsPageTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 73 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T18 — Page SCR-02: origins, thinking, provider errors

## Place in the sequence

- **Blocked by:** T17 — SCR-01 (same file) · **Blocks:** T20 — docs · **Wave:** 2.
- **Lane:** shares `index.html` and page fixtures with T17 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** to see, for every move, whether its cell came from the strategy itself, the language model's answer or a fallback move, with the attempts and thinking time, and to see that a model player is thinking while I wait
> **So that** a slow or failing model never looks like a stuck board, and a fallback move is never mistaken for the model's choice
>
> — `spec.md §4, US-02, verbatim` · full text: [spec.md](../spec.md)

The live view: every row tagged with its origin, a thinking row the page derives itself, and provider-named errors.

## Inlined context

> - **Each player's strategy and language model is known before any move is drawn.** After the page's own Start, from the `createSession` response. When following from a link or a reload, it calls `GET /api/v1/sessions/{id}` alongside opening the stream. A `404` there leads to SCR-03. Any other failure of that call only drops the Players line and the thinking row.
> - **The thinking row.** "#N P is thinking…" as the last `MoveLog` row (the existing `placeholder` style) **iff** the simulation is running, the game status is `IN_PROGRESS`, and the player to move uses the `model` strategy. The player to move is X when the number of drawn moves is even, O otherwise. N is that count + 1. Recomputed after every `move` event, removed on `finished` / `errored`. Never sent by the server.
> - **The origin is shown on every row, in every session.** Row = "#N X → row r, col c" + one `OriginTag`: `STRATEGY` → `strategy` (`--strategy`, muted); `MODEL` → `model · <attempts> attempt(s) · <t> s` (`--model`, accent); `FALLBACK` → `fallback · <attempts> attempt(s) · <t> s · <reason>` (`--fallback`, warning, never styled like `--model`). `<t>` = `thinkingTimeMs / 1000` with one decimal. `<reason>`: `NO_USABLE_ANSWER` "no usable answer", `NO_ANSWER_IN_TIME` "no answer in time", `PROVIDER_TEMPORARILY_UNAVAILABLE` "the model provider was temporarily unavailable".
> - **Replayed rows look exactly like live ones.** **Only the system's own wording is shown.**
>
> — `screens.md §Rules that hold on every screen, abridged` · full text: [screens.md](../screens.md)

> | empty — thinking | Running, no move yet, X uses `model`: `MoveLog` reads "#1 X is thinking…" within 500 ms of the start response. Players line names X's language model |
> | empty — waiting | X does not use `model`: "Waiting for the first move…" + Players line "Players: X random · O model (Qwen/Qwen3.5-9B)" |
> | default (live) | rows + `OriginTag`; thinking row recomputed; alternates X/O in model vs model; reload recomputes from the replay |
> | error — provider refused | `errored` kind `PROVIDER_KEY_REFUSED` / `PROVIDER_CREDIT_EXHAUSTED` / `PROVIDER_MODEL_UNAVAILABLE`: `Notice` shows `message`; thinking row removed; board/log at last confirmed move; Simulation: errored |
> | error — provider or strategy failed | `PROVIDER_FAILED` / `STRATEGY_FAILED`: as above with that message |
> | error — engine kinds | unchanged; notice names the engine, never the provider; no fallback row |
> | loading — details failed | details call fails (not 404): stream still drives board and log **with** tags; no Players line, no thinking row, no Notice |
>
> — `screens.md §SCR-02, states table, abridged` · full text: [screens.md](../screens.md)

> **New component** `OriginTag`: an inline badge after each `MoveLog` row, variants `--strategy`, `--model`, `--fallback`; `--fallback` uses a new warning token (e.g. `--warn-bg` / `--warn-border`).
>
> — `screens.md §New components, abridged` · full text: [screens.md](../screens.md)

> First sign of life: the page shows "thinking" for a model player within 500 ms of Start, or of the previous confirmed move. Measurement: page component test against a scripted server.
>
> — `spec.md §6, First sign of life, verbatim` · full text: [spec.md](../spec.md)

Wireframes D1, E1, G1 are in [screens.md](../screens.md). Hard rule as T17: one inline `index.html`, no toolchain.

**Fallback:** insufficient or contradicted by the code → read [screens.md](../screens.md) SCR-02 and [events.md](../contracts/events.md). Do not guess.

## Data delta

No DB changes.

## API contract

Consumed: `GET /api/v1/sessions/{id}` (`strategyX/O`, `languageModelX/O`); SSE `move` with `origin {kind, attempts, thinkingTimeMs, fallbackReason}`; `errored` with `kind` ∈ the five new values and fixed `message`.

— `contracts/openapi.yaml + events.md, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

## Acceptance criteria

### AC-02 — happy path: model against model

> **Given** a model provider key is set, and a demo viewer has chosen the model strategy for both players, with a different offered language model for each
> **When** the demo viewer presses Start and the game is played out
> **Then** each player's moves are asked only of its own language model, and the game ends with a win or a draw shown as before
>
> — `spec.md §5, AC-02, verbatim` · full text: [spec.md](../spec.md)

### AC-04 — happy path: move origin

> **Given** a demo viewer is following any session, with or without a model player
> **When** each move is confirmed
> **Then** the move log shows, next to the move number, player and cell, its move origin: "strategy" for random and rule-based moves; "model" for a cell the language model chose, with the attempts (1–3 by default) and the thinking time; or "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason (no usable answer, no answer in time, or the model provider was temporarily unavailable). When attempts failed for different causes, the reason is the cause that ended the budget: "no answer in time" if the time ran out while an answer was still awaited, otherwise the cause of the last failed attempt
>
> — `spec.md §5, AC-04, verbatim` · full text: [spec.md](../spec.md)

### AC-09 — error: a permanent provider refusal (page part)

> **Then** no fallback move is made. The session ends as errored at once, the demo viewer is told live which of the three it was (for example "the model provider refused the key"), and the board stays at the last confirmed move
>
> — `spec.md §5, AC-09, abridged (Then)` · full text: [spec.md](../spec.md)

### AC-10 — cross-context: provider failures are not engine failures

> **Given** a session with a model player ends as errored, or a model move falls back, because of the model provider
> **When** the demo viewer sees the reason live or after a reload, or a hiring reviewer reads the session's details
> **Then** the reason names the model provider and never the engine. An engine failure in the same session is still reported as an engine failure (auto-play-game AC-07, AC-07b, AC-09), and an unexpected fault in the model strategy is reported as a model-strategy fault, not as "the game engine is unavailable"
>
> — `spec.md §5, AC-10, verbatim` · full text: [spec.md](../spec.md)

### AC-10b — error: any other provider failure or a model-strategy fault (page part)

> **Then** no fallback move is made. The session ends as errored at once, the board stays at the last confirmed move, and the demo viewer is told live, in the system's own words, that the model provider failed unexpectedly or that the model strategy failed.
>
> — `spec.md §5, AC-10b, abridged (Then)` · full text: [spec.md](../spec.md)

### AC-12 — cross-context: the move origin survives a reload

> **Given** a session, with or without a model player, has confirmed moves 1 to N
> **When** a demo viewer reloads the page or opens the session's link in another tab, or a hiring reviewer asks for the session's details
> **Then** every confirmed move shows the same move origin, attempts and thinking time as were shown live, with no move missing its origin. A move whose confirmation was retried after a timeout shows its origin once
>
> — `spec.md §5, AC-12, verbatim` · full text: [spec.md](../spec.md)

### AC-17 — domain invariant: pace includes thinking time (page part: thinking indicator)

> **Then** the model player's language model is asked right after the previous move is confirmed (or right after the game starts, for the first move), and the "thinking" indicator shows from that moment.
>
> — `spec.md §5, AC-17, abridged (first sentence of Then)` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `OriginTag` CSS (3 variants, new warning token) + render helper — `index.html`
- [ ] players state from the create response, or `GET /sessions/{id}` on follow (404 → SCR-03, other failure → drop Players line + thinking row)
- [ ] thinking row derivation per the rule; removed on terminal events
- [ ] Players line; provider/strategy `errored` notices show `message` verbatim
- [ ] `ScriptedSessionServer` scripts `move` payloads with origins, details responses, the five new `errored` kinds
- [ ] `LiveViewPageTest`: tags for each kind; thinking row ≤ 500 ms after start response and after each `move`; model vs model alternation; reload shows identical tags and recomputed thinking row; `ErrorsPageTest`: each new errored kind, engine kinds unchanged, details-failed state

## Edge cases

| Case | Behaviour |
|---|---|
| `thinkingTimeMs: 10000` | `10.0 s` |
| `attempts: 1` | "1 attempt" (singular) |
| replayed `move` with an already drawn `seq` | ignored (no duplicate row/tag) |
| last move wins the game | no thinking row after it |
| details call 500 | board/log/tags still shown; no Players line, no thinking row, no Notice |

## Definition of Done

- [ ] page tests pass for every SCR-02 state row and every edge case
- [ ] fallback tag is visually distinct from model (asserted class, not colour)
- [ ] existing auto-play-game page tests still green
- [ ] `./gradlew spotlessCheck compileTestJava test` green
