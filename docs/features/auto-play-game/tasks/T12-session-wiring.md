---
id: T12
title: "Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor"
layer: "wiring"
deps: ["T11"]
blocks: ["T13", "T15"]
acs: ["AC-01", "AC-03"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/config/", "session-service/src/main/resources/application.yml", "session-service/src/test/java/com/tictactoe/session/config/"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # 41 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T12 — Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor

## Place in the sequence

- **Blocked by:** T11 — End a session honestly on engine failure: bounded retry, refusals, lost game · **Blocks:** T13 — Serve the session REST API: strategies, create, start and details, T15 — Sweep expired sessions and games on offset retention timers in both services · **Wave:** 6 (after T11).
- **Lane:** shares `session-service/src/main/java/com/tictactoe/session/config/`, `session-service/src/main/resources/application.yml` with T15 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** each confirmed move to appear on the board one at a time at a watchable pace, with a move log and the current status
> **So that** I can follow the game to its win or draw
>
> — `spec.md §4, US-02, verbatim` · full text: [spec.md](../spec.md)

The composition root: the operator-set pace, the limit of 100 and every timeout reach the code from one validated properties class.

## Inlined context

> | Configuration | `@ConfigurationProperties` in `config/`, `@Validated`. *Feature:* `SimulationProperties` (pace 0.5–2 s with default 1 s, retry budget 5 s, backoff 100 ms ×2 capped at 1 s, connect timeout 500 ms, read timeout 1 s, running-session limit 100, retention, SSE heartbeat). The engine's retention lives in its own properties. Each value is documented once, next to its property | CLAUDE.md + here |
>
> — `sad.md §8, Configuration, verbatim` · full text: [sad.md](../sad.md)

> **Hard rule:**
> - **Injection:** constructor injection only. Config goes through `@ConfigurationProperties` in `config/`.
>
> — `CLAUDE.md §Conventions, Injection, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

> | Concurrency | ≤ 100 sessions that are created or running (this is the running-session limit; the 101st Start is refused); 0 cross-session move mixing with 20 parallel sessions | slice test running 20 sessions in parallel + a limit test |
>
> — `spec.md §6, Concurrency, verbatim` · full text: [spec.md](../spec.md)

> Start … hands the session to a virtual-thread executor and returns.
>
> — `adr/0004-run-each-simulation-on-its-own-virtual-thread.md Decision outcome, abridged` · full text: [0004-run-each-simulation-on-its-own-virtual-thread.md](../adr/0004-run-each-simulation-on-its-own-virtual-thread.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface. Binds the existing `engine.base-url` (`ENGINE_BASE_URL`) into the `EngineClient` bean.

## Acceptance criteria

### AC-01 (US-01) — happy path

> **Given** a demo viewer on the game page has chosen the rule-based strategy for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** the system creates a new session with those strategies and starts its simulation straight away (creating a session and starting its simulation are two distinct steps; Start performs both), the page starts following that session without waiting for the game to finish, and, at the default pace, the first confirmed move appears within 2 seconds
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

### AC-03 (US-01) — domain invariant: running-session limit

> **Given** the number of running sessions has reached the running-session limit
> **When** a demo viewer presses Start
> **Then** the system creates no session and tells the demo viewer that too many games are running and to try again shortly
>
> — `spec.md §5, AC-03, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `SimulationProperties` (`@ConfigurationProperties("simulation")`, `@Validated`): pace (default 1 s, 0.5–2 s), retry budget 5 s, backoff 100 ms / cap 1 s, connect 500 ms, read 1 s, session limit 100, SSE heartbeat 15 s — each value documented once next to its property — `session-service/src/main/java/com/tictactoe/session/config/SimulationProperties.java`
- [ ] Beans: `Clock.systemUTC()`, `Random`, a sleeping `Pacer`, `Executors.newVirtualThreadPerTaskExecutor()` (closed on shutdown), `EngineClient` + `RestClient`, catalog, feed, runner, use cases — `session-service/src/main/java/com/tictactoe/session/config/`
- [ ] `simulation:` block in `session-service/src/main/resources/application.yml`
- [ ] Config test (defaults bound; pace 3 s rejected at startup) — `session-service/src/test/java/com/tictactoe/session/config/`

## Edge cases

| Case | Behaviour |
|---|---|
| `simulation.pace=3s` | Startup fails with a validation error |
| No `simulation` block | Defaults apply (pace 1 s, limit 100) |
| App shutdown mid-game | Executor closed; no hang (durability is none by design) |

## Definition of Done

- [ ] The session application context starts with SimulationProperties bound to the documented defaults (pace 1 s, budget 5 s, limit 100, …), fails to start with a pace outside 0.5–2 s, and the existing smoke test still passes.
- [ ] `SimulationPropertiesTest` (or a config slice) passes
- [ ] `SessionApplicationSmokeTest` still passes
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
