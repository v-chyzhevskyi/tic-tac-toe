---
id: T08
title: "Create, start and fetch sessions with an atomic running-session limit"
layer: "app"
deps: ["T04", "T05"]
blocks: ["T10"]
acs: ["AC-02", "AC-03", "AC-16", "AC-18"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/app/SessionRepository.java", "session-service/src/main/java/com/tictactoe/session/app/CreateSession.java", "session-service/src/main/java/com/tictactoe/session/app/StartSimulation.java", "session-service/src/main/java/com/tictactoe/session/app/GetSession.java", "session-service/src/main/java/com/tictactoe/session/app/SimulationLauncher.java", "session-service/src/main/java/com/tictactoe/session/adapters/out/memory/", "session-service/src/main/java/com/tictactoe/session/domain/SessionLimitReachedException.java", "session-service/src/main/java/com/tictactoe/session/domain/SessionNotFoundException.java", "session-service/src/test/java/com/tictactoe/session/app/CreateSessionTest.java", "session-service/src/test/java/com/tictactoe/session/app/StartSimulationTest.java", "session-service/src/test/java/com/tictactoe/session/adapters/out/memory/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 59 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T08 — Create, start and fetch sessions with an atomic running-session limit

## Place in the sequence

- **Blocked by:** T04 — Model the Session aggregate and its simulation-state machine, T05 — Implement the random and rule-based strategies and the strategy catalog · **Blocks:** T10 — Run each session's game on a virtual thread: create, choose, submit, record, pace · **Wave:** 3 (after T04, T05).
- **Lane:** shares `session-service/src/main/java/com/tictactoe/session/adapters/out/memory/` with T15 — serialized.

## Why (user story)

> **As a** demo viewer
> **I want** to choose a strategy for each player and press Start
> **So that** a new session plays a whole game on its own, without any input from me
>
> — `spec.md §4, US-01, verbatim` · full text: [spec.md](../spec.md)

> **As a** hiring reviewer
> **I want** no one but a session's automated players to be able to change its game through the game page or the session, and sessions to be impossible to discover without their identifier
> **So that** "played automatically by the services" actually holds
>
> — `spec.md §4, US-09, verbatim` · full text: [spec.md](../spec.md)

Session creation and Start as two distinct steps, with the running-session limit, the play-once rule and the unknown-id outcome enforced atomically.

## Inlined context

> | Concurrency | Atomic `compute` per aggregate in each in-memory repository. *Feature:* concurrent submissions of the same `seq` serialize inside the engine's per-game `compute` (AC-14b). The `SessionFeed` per-session lock guards snapshot vs publish (ADR-0006). The running-session limit (100, counting created and running) is an atomic check-and-reserve on the **create** operation, so simultaneous creates cannot exceed it and a refused create leaves no session (AC-03). A slot is released when the session finishes or errors, or when retention removes a never-started session. `created → running` is a compare-and-set inside `compute` (AC-18) | CLAUDE.md + [ADR-0006](adr/0006-replay-confirmed-moves-on-every-sse-subscription.md) + here |
>
> — `sad.md §8, Concurrency, verbatim` · full text: [sad.md](../sad.md)

> There is **no** list or search access, by design (AC-16).
>
> — `data-model.md §Entities, Session access patterns, verbatim` · full text: [data-model.md](../data-model.md)

> Creates a session in state CREATED … The running-session limit (100 sessions that are created or running) is checked and a slot reserved in one atomic step, so a refused create leaves no session (AC-03). Does not start the game: Start calls create, then start (AC-01).
>
> — `contracts/openapi.yaml createSession description, abridged` · full text: [openapi.yaml](../contracts/openapi.yaml)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes — in-memory map + counter.

| Index | Columns | Query it serves |
|---|---|---|
| `sessions` map key | `Session.id` | get details, start (compare-and-set), stream subscription, the loop's record-and-publish. Unknown key → the single unknown-session response (AC-16) |
| active-slot counter (`AtomicInteger` in `InMemorySessionRepository`) | count of sessions in `CREATED` or `RUNNING` | one atomic check-and-reserve on create (AC-03). Released exactly once, inside the same `compute` that moves a session to `FINISHED` / `ERRORED` or removes a never-started session |

— `data-model.md §Indexes, rows sessions map key + active-slot counter, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface (T13 maps these use cases to `createSession` / `startSimulation` / `getSession`).

## Acceptance criteria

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

### AC-16 (US-09) — authorization

> **Given** a hiring reviewer or demo viewer does not know a session's identifier
> **When** they address a session in any way — asking for its details, following it live, or starting its simulation — using an unknown or mistyped identifier
> **Then** the response for an unknown, made-up, or retention-expired identifier is identical, reveals neither whether such a session ever existed nor any other session's data, and the system offers no way to list sessions
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

### AC-18 (US-07) — domain invariant: a session plays its game once

> **Given** a session whose simulation state is running, finished or errored (only a created session can be started)
> **When** a simulation of that session is requested again
> **Then** the system refuses, explaining that a session plays its game only once, and the existing game is untouched
>
> — `spec.md §5, AC-18, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `SessionRepository` port: create-with-slot (throws `SessionLimitReachedException`), find by id, atomic update by id; `SimulationLauncher` port (implemented by T10) — `session-service/src/main/java/com/tictactoe/session/app/`
- [ ] `InMemorySessionRepository`: `ConcurrentHashMap` + `AtomicInteger`, slot released exactly once on the transition to FINISHED/ERRORED inside the same `compute` — `session-service/src/main/java/com/tictactoe/session/adapters/out/memory/`
- [ ] `CreateSession` (catalog check first, then reserve; limit passed as a plain parameter), `StartSimulation` (compare-and-set inside `compute`, then launch once, outside the lock), `GetSession` — `session-service/src/main/java/com/tictactoe/session/app/`
- [ ] `SessionNotFoundException` (message carries no id), `SessionLimitReachedException` — `session-service/src/main/java/com/tictactoe/session/domain/`
- [ ] Unit tests incl. concurrent creates and concurrent starts — `session-service/src/test/java/com/tictactoe/session/app/`, `session-service/src/test/java/com/tictactoe/session/adapters/out/memory/`

## Edge cases

| Case | Behaviour |
|---|---|
| Unknown strategy | Refused before any slot is reserved; nothing stored (AC-02) |
| 101st create, incl. simultaneous creates | `SessionLimitReachedException`, nothing stored (AC-03) |
| Start twice / concurrently | Exactly one launch; the other gets `SessionAlreadyStartedException` (AC-18) |
| Start / get with an unknown id | `SessionNotFoundException`, identical for every unknown id (AC-16) |
| Session finishes or errors | Slot released once; a second terminal update does not release again |

## Definition of Done

- [ ] Unit tests show 150 concurrent creates against a limit of 100 accept exactly 100, a refused create stores nothing, two concurrent starts launch the simulation once, and an unknown id raises SessionNotFound.
- [ ] `CreateSessionTest`, `StartSimulationTest`, `InMemorySessionRepositoryTest` pass, incl. the concurrency cases
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
