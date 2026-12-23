---
status: current
mode: greenfield-bootstrap   # target foundation: what /sdd:scaffold materializes; refresh with /sdd:survey afterwards
updated_at: "2026-12-22"
reflects_commit: "4f87a86"
# machine-readable keys — the DECIDED toolchain (greenfield); "" = not decided.
language: "java 21"
build_cmd: "./gradlew build"
test_cmd: "./gradlew test"
lint_cmd: "./gradlew spotlessCheck"
migration_tool: ""           # none by decision: in-memory state only (ADR-0003)
frontend: "static html + vanilla js (served by session-service)"
---

# Architecture map — sdd-tic-tac-toe

> **Target foundation** (greenfield). No code exists yet. This file fixes the stack, structure and
> conventions that `/sdd:scaffold` materializes and that every feature follows. Once the skeleton
> exists, re-run `/sdd:survey` so this map describes real files (`mode: current`).
> Intent comes from `docs/idea-brief.md`: a distributed Tic Tac Toe
> take-home for a Backend Engineer role. Two microservices play a game against each other automatically,
> and a single page shows the moves live.

## Stack

- Language / runtime: **Java 21** (Gradle toolchain; the build provisions JDK 21 even when a newer JDK is installed). See [ADR-0001](adr/0001-java-spring-boot-gradle.md).
- Frameworks: **Spring Boot** (latest stable at scaffold time), using Spring MVC on **virtual threads** (`spring.threads.virtual.enabled=true`), `SseEmitter` for server push, `RestClient` for the service-to-service HTTP calls, Actuator for health.
- Build: **Gradle (Kotlin DSL) multi-project + wrapper** (`./gradlew`), so the reviewer doesn't need Gradle installed.
- Test: JUnit 5 + AssertJ; WireMock for the stubbed engine; a `system-tests` subproject that boots both real jars.
- Lint: Spotless + google-java-format (`./gradlew spotlessCheck`, `spotlessApply` to fix).
- Run: `./run.sh` (primary, needs only Java) and `docker compose up` (alternative, verified in CI).

## C4 — target baseline

```mermaid
C4Container
    title Target containers - sdd-tic-tac-toe
    Person(viewer, "Demo viewer / hiring reviewer", "Starts a simulation and watches the board")
    Container(ui, "Game page", "Static HTML + vanilla JS, EventSource", "Start button, renders the board move by move")
    Container(session, "Game Session Service", "Java 21, Spring Boot, port 8080", "Owns sessions, runs the background auto-play loop, pushes moves over SSE, serves the page")
    ContainerDb(sessionStore, "Session store", "In-memory map", "Sessions + confirmed move log")
    Container(engine, "Game Engine Service", "Java 21, Spring Boot, port 8081", "Authority on board and status: validates sequenced moves, decides win/draw")
    ContainerDb(engineStore, "Game store", "In-memory map", "Boards, next expected sequence, status")
    Rel(viewer, ui, "Uses", "Browser")
    Rel(ui, session, "POST start, GET SSE stream", "HTTP/JSON, text/event-stream")
    Rel(session, sessionStore, "Reads/writes")
    Rel(session, engine, "Create game, submit sequenced move", "HTTP/JSON, timeout + retry with backoff")
    Rel(engine, engineStore, "Reads/writes")
```

## Module inventory

Target. Each service is an independent Gradle subproject with **no shared code** (ADR-0002). Each one owns its own API DTOs.

| Module | Path | Layers | Wired at | Responsibility |
|---|---|---|---|---|
| engine-service | `engine-service/` | domain / app / adapters(in: web, out: memory) / config | `engine-service/src/main/java/com/tictactoe/engine/EngineApplication.java` (S1) | Board, move validation, sequence checks with idempotent replay, outcome (win/draw); the single owner of board state |
| session-service | `session-service/` | domain / app / adapters(in: web + SSE, out: engine client, memory) / config | `session-service/src/main/java/com/tictactoe/session/SessionApplication.java` (S1) | Sessions, background simulation loop, pluggable move strategies, retry/backoff, SSE broadcast, serves the static page |
| system-tests | `system-tests/` | test only | `system-tests/build.gradle.kts` (S3) | Boots both bootJars as processes on free ports; plays one full game over real HTTP |

Package layout inside a service (`com.tictactoe.<service>`):

```
domain/            pure Java: records, enums, rules. No Spring imports.
app/               use cases (application services) + ports (interfaces the app needs)
adapters/in/web/   @RestController, request/response DTOs, SSE endpoints, ProblemDetail mapping
adapters/out/...   port implementations: memory/ (ConcurrentHashMap repos), engine/ (RestClient, session-service only)
config/            @Configuration: beans, properties (@ConfigurationProperties), timeouts
```

Dependency rule: `adapters → app → domain`. `domain` depends on nothing. `app` depends only on `domain` and its own port interfaces.

## Conventions (the rules a new feature must match)

Greenfield: the cited files are **targets**. The scaffold task in brackets creates each one.

- **Module wiring / registration:** constructor injection only (no field `@Autowired`). Each port gets exactly one adapter bean. Configuration goes in `config/` via `@ConfigurationProperties`, e.g. `session-service/src/main/java/com/tictactoe/session/config/EngineClientProperties.java` (later feature). Base pattern is in the `*Application.java` files (S1).
- **Error handling:** domain rule violations are typed exceptions in `domain/`, mapped to **RFC 9457 Problem Details** (`application/problem+json`) by one `@RestControllerAdvice` per service in `adapters/in/web/`. Expected engine responses: an identical retry of an applied sequence returns its original confirmation; 409 for a different cell under an applied sequence or a gap; 422 for an illegal move or a move after game over; 404 for an unknown game (feature ADR [auto-play-game/0003](features/auto-play-game/adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md)). Never return a 200 that carries an error body.
- **IDs:** `UUID` (`UUID.randomUUID()`), generated by the owning service. The engine generates the game id and the session generates the session id. Moves are identified by `(gameId, seq)`, where `seq` starts at 1 and increments.
- **Persistence:** in-memory only, behind a repository port (`app/…Repository` interface → `adapters/out/memory/InMemory…Repository`, a `ConcurrentHashMap`). Updates are atomic per aggregate (`compute`). There is no DB and no migrations (ADR-0003).
- **Migrations:** N/A, because there is no datastore. A real store would bring its own migration tool, and that is a new ADR.
- **State authority:** the engine is the **only** authority on board and status. The session records only moves the engine has confirmed. Every move carries `seq`. The engine replays the original confirmation for an identical retry and rejects a conflicting or out-of-order `seq`, which makes a retry after a timeout safe (idempotent).
- **Inter-service communication:** synchronous HTTP/JSON from session to engine via `RestClient`, with explicit connect/read timeouts and bounded retry with backoff. The engine never calls the session.
- **Server push:** `SseEmitter` on the session service. One event per confirmed move, plus terminal events (`finished`, `errored`). The page uses the browser's native `EventSource`.
- **Tests:** three tiers (in line with idea-brief §6 and §7):
  1. *unit*: `domain` and `app` in plain JUnit 5 + AssertJ, no Spring context, e.g. `engine-service/src/test/java/com/tictactoe/engine/domain/…Test.java`;
  2. *service slice / integration*: `@SpringBootTest(webEnvironment = RANDOM_PORT)` per service. The session service runs against a **WireMock** engine to cover timeouts, retries and errors;
  3. *system*: `system-tests/` boots both real jars and plays one full game (S3).
  All three run with `./gradlew test` and need no Docker. Test class names follow `<Subject>Test`.
- **Formatting / lint:** google-java-format via Spotless. CI fails on `spotlessCheck`.
- **Logging:** SLF4J, with `gameId` / `sessionId` in MDC on the simulation loop and the engine client.
- **UI / styling:** a single `index.html` + inline vanilla JS/CSS in `session-service/src/main/resources/static/`, with no build toolchain (see §Frontend).

## Datastores

| Store | Engine | Accessed via | Notes |
|---|---|---|---|
| Game store (engine) | in-memory `ConcurrentHashMap` | `InMemoryGameRepository` (port in `engine/app`) | Lost on restart, which is accepted (ADR-0003) |
| Session store (session) | in-memory `ConcurrentHashMap` | `InMemorySessionRepository` (port in `session/app`) | Lost on restart. The persistence/recovery strategy is described in the README, not built |

## Frontend / UI foundation

Deliberately minimal (idea-brief §5: no separate front-end app).

- **Component library / design system:** none. One page, `session-service/src/main/resources/static/index.html` (S4).
- **Design tokens:** a handful of CSS custom properties at the top of the page's `<style>`.
- **Styling approach:** plain inline CSS. A CSS grid for the 3×3 board.
- **Shared primitives:** the board grid, `Button`, `StatusLine`, `MoveLog`, `StrategyPicker` (a labelled native `<select>`, also used for the language model pickers), `Notice` (`error` / `info`, `role="alert"`) and `OriginTag` (llm-players): an inline badge after each `MoveLog` row with variants `--strategy` (muted), `--model` (accent) and `--fallback` (warning; never styled like `--model`).
- **Tokens added by llm-players:** `--warn-bg`, `--warn-border`, `--warn-fg`, used only by `OriginTag--fallback`.
- **State / data-fetching:** `fetch` for `POST` start and `EventSource` for the SSE stream. No libraries.
- **Closest UI precedent:** the placeholder `index.html` from S4. Every UI change edits that one file.

## Where things live / closest precedents

- A new **game rule / outcome logic** → `engine-service/…/engine/domain/`, unit-tested without Spring.
- A new **engine endpoint** → `engine-service/…/engine/adapters/in/web/`, with its error mapped in the service's `@RestControllerAdvice`.
- A new **move strategy** (e.g. random, rule-based) → `session-service/…/session/domain/strategy/`, implementing the strategy interface, selected per player when the session is created.
- **Simulation loop / scheduling / cancellation** → `session-service/…/session/app/`. Retry/backoff config goes in `config/`.
- A **UI change** → the single `index.html`.
- Precedents: none yet. After the first feature lands, re-survey to cite it here.

## Constraints & known tech-debt

- **Single instance per service:** in-memory state means no horizontal scaling, and a restart loses games. Documented, not solved (ADR-0003).
- **No service discovery or API gateway:** the engine URL is configuration (`ENGINE_BASE_URL`, default `http://localhost:8081`). The README explains when you'd add them (idea-brief §5).
- **The two services share no code:** the contract is held by the WireMock tests and the system test, not the compiler (ADR-0002). The system test is therefore mandatory in CI.
- **Docker path is verified only in CI:** the author's machine has no Docker, so `./run.sh` is the path tested locally.
- **Ports:** session 8080 (page + API), engine 8081.

## Reconciliation with the authored architecture doc

No authored architecture doc exists (`docs/architecture.md`, `ARCHITECTURE.md`, `CLAUDE.md`, ADRs: none before this run). This map is the reference. The source of intent is `docs/idea-brief.md`, and the map follows it: §5 out-of-scope items (no gateway, discovery, durable storage, front-end toolchain) and the §7 recommendation (engine as authority, sequenced idempotent moves, retry with backoff, SSE, pluggable strategies, layered tests). The §8 open question "how is the system run" is resolved here: `./run.sh` is primary, `docker compose up` is the alternative.
