---
id: T21
title: "Close the engine port in Docker, update CI, and document run, test and limits in the README"
layer: "docs"
deps: []
blocks: []
acs: ["AC-17", "AC-19"]
files_hint: ["docker-compose.yml", ".github/workflows/ci.yml", "README.md"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # 42 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T21 — Close the engine port in Docker, update CI, and document run, test and limits in the README

## Place in the sequence

- **Blocked by:** nothing (starts in wave 1) · **Blocks:** nothing · **Wave:** 1 (no prerequisites).
- **Lane:** own lane.

## Why (user story)

> **As a** hiring reviewer
> **I want** one command to start the whole system and one command to run every test, including a full automated game across both services, with no extra infrastructure
> **So that** I can judge the work in a single sitting
>
> — `spec.md §4, US-08, verbatim` · full text: [spec.md](../spec.md)

> **As a** hiring reviewer
> **I want** no one but a session's automated players to be able to change its game through the game page or the session, and sessions to be impossible to discover without their identifier
> **So that** "played automatically by the services" actually holds
>
> — `spec.md §4, US-09, verbatim` · full text: [spec.md](../spec.md)

The reviewer's path in: one start command, one test command, and a containerised run in which a move cannot bypass the session.

## Inlined context

> - **Containerised, the alternative path, verified in CI only:** `docker compose up --build` runs the two images on one compose network. **Only `session-service` (8080) is published.** `engine-service` is reachable only on the compose network (`expose: 8081` instead of `ports: 8081:8081`), so a move cannot bypass the session (spec §6.1, AC-17). In this mode the hiring reviewer reads the engine's view of a game with `docker compose exec`, or uses the local run. The README says so. *(One `tasks` item changes `docker-compose.yml` **and** `.github/workflows/ci.yml`, whose Docker job curls `localhost:8081` today. The engine's health is then checked by the compose healthcheck, which `docker compose up --wait` already waits on, plus a step that asserts 8081 is not reachable from the host.)*
>
> — `sad.md §7, Containerised path, verbatim` · full text: [sad.md](../sad.md)

>   - Moving around the session, directly at the engine: the engine is not exposed beyond the deployment boundary in the containerised run; in the local run the engine is directly reachable — such a move is refused by the move-number rules or ends the session as errored (never a silently corrupted board); this is an accepted limitation documented in the README, and AC-17 is guaranteed through the game page and the session only.
>
> — `spec.md §6.1, abuse case: moving around the session, verbatim` · full text: [spec.md](../spec.md)

> Durable storage and recovery across restarts — a persistence/recovery strategy is described in the README, not built. Service discovery and an API gateway — the README explains when they would be added.
>
> — `spec.md §3, Non-goals (README items), abridged` · full text: [spec.md](../spec.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-17 (US-09) — authorization

> **Given** a session is running
> **When** anyone other than that session's automated players tries, through the game page or the session, to place a move in that session
> **Then** the system refuses, the board and move log are unchanged, and the game page offers no control for placing a move
>
> — `spec.md §5, AC-17, verbatim` · full text: [spec.md](../spec.md)

### AC-19 (US-08) — happy path

> **Given** a clean checkout of the repository and only the prerequisites listed in the README
> **When** a hiring reviewer runs the single documented start command and, separately, the single documented test command
> **Then** the game page opens and Start plays a game to its result, and every test passes — including a full automated game across both services — without a container runtime
>
> — `spec.md §5, AC-19, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `docker-compose.yml`: engine `expose: ["8081"]` instead of `ports`, keep the healthcheck the session's `depends_on: service_healthy` needs
- [ ] `.github/workflows/ci.yml`: drop `curl localhost:8081`; rely on `up --wait`; add a step asserting `localhost:8081` is **not** reachable; keep the 8080 checks and the "Start Simulation" grep
- [ ] `README.md`: prerequisites (JDK 21 only), `./run.sh`, `./gradlew test`, Docker path + reading the engine view via `docker compose exec`, accepted limitation (engine reachable in the local run), durability none + persistence/recovery strategy, discovery/gateway rationale

## Edge cases

| Case | Behaviour |
|---|---|
| Engine healthcheck inside the compose network | Still gates the session's start (`service_healthy`) |
| Port 8081 probe | Must fail fast (`--max-time`), and the step fails if it succeeds |

## Definition of Done

- [ ] docker compose publishes only 8080 (engine on expose: 8081 with a healthcheck), the CI Docker job asserts 8081 is not reachable from the host instead of curling it, and the README gives the one start and one test command, prerequisites, the local-run engine-reachability limitation, durability none plus the persistence/recovery strategy, and why there is no discovery or gateway.
- [ ] CI `docker` job green with the new assertion
- [ ] README commands match `CLAUDE.md` §Commands
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
