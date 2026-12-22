---
id: T15
title: "Sweep expired sessions and games on offset retention timers in both services"
layer: "app"
deps: ["T02", "T12"]
blocks: []
acs: ["AC-16"]
files_hint: ["engine-service/src/main/java/com/tictactoe/engine/app/ExpireGames.java", "engine-service/src/main/java/com/tictactoe/engine/config/", "engine-service/src/main/resources/application.yml", "engine-service/src/test/java/com/tictactoe/engine/app/ExpireGamesTest.java", "session-service/src/main/java/com/tictactoe/session/app/ExpireSessions.java", "session-service/src/main/java/com/tictactoe/session/config/SimulationProperties.java", "session-service/src/main/java/com/tictactoe/session/adapters/out/memory/", "session-service/src/main/resources/application.yml", "session-service/src/test/java/com/tictactoe/session/app/ExpireSessionsTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # 41 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T15 — Sweep expired sessions and games on offset retention timers in both services

## Place in the sequence

- **Blocked by:** T02 — Store games atomically and add the CreateGame, SubmitMove and GetGame use cases, T12 — Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor · **Blocks:** nothing · **Wave:** 7 (after T02, T12).
- **Lane:** shares `engine-service/src/main/java/com/tictactoe/engine/app/ExpireGames.java`, `engine-service/src/main/java/com/tictactoe/engine/config/`, `engine-service/src/test/java/com/tictactoe/engine/app/ExpireGamesTest.java` with T02 — serialized; shares `session-service/src/main/java/com/tictactoe/session/adapters/out/memory/` with T08 — serialized; shares `session-service/src/main/java/com/tictactoe/session/config/SimulationProperties.java`, `session-service/src/main/resources/application.yml` with T12 — serialized.

## Why (user story)

> **As a** hiring reviewer
> **I want** no one but a session's automated players to be able to change its game through the game page or the session, and sessions to be impossible to discover without their identifier
> **So that** "played automatically by the services" actually holds
>
> — `spec.md §4, US-09, verbatim` · full text: [spec.md](../spec.md)

Bounded memory and the "retention-expired" case of AC-16: expired sessions disappear without a trace that differs from never having existed.

## Inlined context

> **Chosen:** option 1, with these values (all in `@ConfigurationProperties`, swept every 60 s, ages read from the injected `Clock`):
>
> | Service | Entry | Removed when |
> |---|---|---|
> | session | finished or errored session | 20 min after it finished or errored |
> | session | created session never started | 15 min after creation |
> | engine | game | 25 min after its last activity (creation or last applied move) |
>
> — `adr/0007-sweep-each-service-on-offset-retention-timers.md Decision outcome, verbatim` · full text: [0007-sweep-each-service-on-offset-retention-timers.md](../adr/0007-sweep-each-service-on-offset-retention-timers.md)

> | Retention of finished sessions | finished/errored sessions and their engine games viewable ≥ 15 min after finishing and removed ≤ 30 min after finishing; an engine game is kept at least as long as its session; a created session whose simulation is never started is removed after 15 min | slice tests with a controlled clock in both services |
>
> — `spec.md §6, Retention, verbatim` · full text: [spec.md](../spec.md)

> Each removal re-checks its condition inside `compute` (returning `null` removes the entry), so a session started at the 15-minute boundary is never swept while it becomes `RUNNING`.
>
> — `data-model.md §Indexes, considered and rejected, abridged` · full text: [data-model.md](../data-model.md)

> The "engine TTL ≥ session TTL + 5 min" retention invariant spans two configuration files. Documented in ADR-0007 and next to both properties.
>
> — `sad.md §11, retention invariant, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes. Reads `Session.createdAt` (never started), `Session.endedAt` (finished/errored), `Game.lastActivityAt`; removal is a hard delete (no tombstone, AC-16); removing a CREATED session releases its active slot.

— `data-model.md §Entities + §Indexes, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface. Effect on the contract: an expired id gets the same `404 session.not_found` / `game.not_found` as an unknown one.

## Acceptance criteria

### AC-16 (US-09) — authorization

> **Given** a hiring reviewer or demo viewer does not know a session's identifier
> **When** they address a session in any way — asking for its details, following it live, or starting its simulation — using an unknown or mistyped identifier
> **Then** the response for an unknown, made-up, or retention-expired identifier is identical, reveals neither whether such a session ever existed nor any other session's data, and the system offers no way to list sessions
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] Engine: `EngineProperties` (game TTL 25 min, sweep 60 s), `ExpireGames` (remove inside `compute` after re-check), `@Scheduled` + `@EnableScheduling` — `engine-service/src/main/java/com/tictactoe/engine/app/`, `engine-service/src/main/java/com/tictactoe/engine/config/`
- [ ] Session: retention fields on `SimulationProperties` (finished 20 min, never-started 15 min, sweep 60 s), `ExpireSessions`, repository removal releasing the slot of a CREATED session — `session-service/src/main/java/com/tictactoe/session/app/`, `session-service/src/main/java/com/tictactoe/session/config/`, `session-service/src/main/java/com/tictactoe/session/adapters/out/memory/`
- [ ] Document "engine TTL ≥ session TTL + 5 min" next to both properties and in both `application.yml` files
- [ ] Tests with `MutableClock` in both services — `engine-service/src/test/java/com/tictactoe/engine/app/`, `session-service/src/test/java/com/tictactoe/session/app/`

## Edge cases

| Case | Behaviour |
|---|---|
| RUNNING session | Never swept |
| Session started exactly at the 15-min boundary | Re-check inside `compute` keeps it |
| Identical retry on an old game | Does not refresh `lastActivityAt`, so it does not extend retention |
| Expired session id on details / start / events | Same 404 as never-existed (AC-16) |

## Definition of Done

- [ ] Clock-controlled tests in both services show a finished session present at 15 min and gone by 21 min, a never-started session gone after 15 min with its slot freed, an engine game present at 21 min and gone by 26 min after its last activity, and an expired session id answering the same 404.
- [ ] `ExpireGamesTest` and `ExpireSessionsTest` pass with the R-1 timings
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
