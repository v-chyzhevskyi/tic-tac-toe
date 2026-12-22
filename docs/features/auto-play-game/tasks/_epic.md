# Epic — auto-play-game

> **Spec:** [spec.md](../spec.md) · **Design:** [sad.md](../sad.md) · **Data model:** [data-model.md](../data-model.md) · **API:** [openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · **Screens:** [screens.md](../screens.md) · **ADRs:** [adr/](../adr/)

## Goal

Ship the whole take-home feature: one press on the game page starts a session that plays a full Tic Tac Toe game against the engine in the background, and the page shows every confirmed move live. This delivers the three spec §2 goals: a reviewer watches a complete game from one press and judges the work in one sitting, the engine is the only owner of game state across timeouts, retries and concurrent sessions, and failures are named live instead of being hidden.

## Scope

- **In:** `engine-service` (domain, store, use cases, web API, retention), `session-service` (session aggregate, strategies, retry budget, engine client, use cases, simulation loop, SSE feed and stream, REST API, wiring, retention), the game page `static/index.html` (SCR-01..03), the session slice tests and the full-game system test, and `docker-compose.yml` / CI / README. Surfaces: `backend-service`, `web-frontend` (`sad.md` frontmatter).
- **Out:** human play or manual moves, durable storage and recovery, service discovery and an API gateway, accounts and authentication, mid-game cancel/pause/step, a separate front-end app with its own toolchain (spec §3).

## Task map

Parallel branches: the engine chain (T01→T03), the session domain (T04, T06 in wave 1), and T21 (compose/CI/README) start together; T08 and T09, T13's successors T14 and T16, and T19/T20 also run side by side.

```mermaid
flowchart LR
    T01["T01 domain: engine domain"]
    T02["T02 infra: engine store + use cases"]
    T03["T03 ports: engine web API"]
    T04["T04 domain: session aggregate"]
    T05["T05 domain: strategies"]
    T06["T06 domain: retry budget"]
    T07["T07 infra: engine client"]
    T08["T08 app: session store + use cases"]
    T09["T09 app: session feed"]
    T10["T10 app: runner happy path"]
    T11["T11 app: runner failures"]
    T12["T12 wiring: session wiring"]
    T13["T13 ports: session REST API"]
    T14["T14 ports: SSE stream"]
    T15["T15 app: retention sweeps"]
    T16["T16 ui: UI start controls"]
    T17["T17 ui: UI live board"]
    T18["T18 ui: UI errors + SCR-03"]
    T19["T19 tests: session slice tests"]
    T20["T20 tests: system test"]
    T21["T21 docs: compose + CI + README"]
    T01 --> T02
    T02 --> T03
    T04 --> T05
    T04 --> T07
    T04 --> T08
    T05 --> T08
    T04 --> T09
    T05 --> T10
    T07 --> T10
    T08 --> T10
    T09 --> T10
    T06 --> T11
    T10 --> T11
    T11 --> T12
    T12 --> T13
    T13 --> T14
    T02 --> T15
    T12 --> T15
    T13 --> T16
    T14 --> T17
    T16 --> T17
    T17 --> T18
    T14 --> T19
    T03 --> T20
    T14 --> T20
```

## Tasks

See [tracker.md](./tracker.md) for status. Machine contract: [tasks.json](../tasks.json).

| # | Task | Layer | Blocked by | DoD (short) |
|---|---|---|---|---|
| T01 | [Implement the engine Game aggregate with sequenced, idempotent move checks](./T01-engine-game-aggregate.md) | domain | — | every ADR-0003 check + win/draw unit-tested |
| T02 | [Store games atomically and add the CreateGame, SubmitMove and GetGame use cases](./T02-engine-game-store-and-use-cases.md) | infra | T01 | two-thread N+1 test: exactly one mark |
| T03 | [Serve the engine game API with RFC 9457 Problem Details](./T03-engine-game-web-api.md) | ports | T02 | slice test: every engine status/Problem code |
| T04 | [Model the Session aggregate and its simulation-state machine](./T04-session-aggregate.md) | domain | — | state machine + idempotent record unit-tested |
| T05 | [Implement the random and rule-based strategies and the strategy catalog](./T05-strategies-and-catalog.md) | domain | T04 | each strategy priority + catalog refusal tested |
| T06 | [Implement the 5 s per-move RetryBudget with capped, jittered backoff](./T06-retry-budget.md) | domain | — | final attempt exactly at deadline, cap 1 s |
| T07 | [Call the engine through a RestClient adapter that classifies every outcome](./T07-engine-client-adapter.md) | infra | T04 | WireMock: every HTTP result → one outcome |
| T08 | [Create, start and fetch sessions with an atomic running-session limit](./T08-session-store-and-use-cases.md) | app | T04, T05 | exactly 100 of 150 concurrent creates; one launch |
| T09 | [Build the SessionFeed: replay-then-live fan-out under a per-session lock](./T09-session-feed.md) | app | T04 | random interleavings: 1..N exactly once |
| T10 | [Run each session's game on a virtual thread: create, choose, submit, record, pace](./T10-simulation-runner-happy-path.md) | app | T05, T07, T08, T09 | X-win and draw played to FINISHED, paced |
| T11 | [End a session honestly on engine failure: bounded retry, refusals, lost game](./T11-simulation-runner-failures.md) | app | T06, T10 | outage/refusal/404/lost-confirmation cases pass |
| T12 | [Wire the session service: SimulationProperties, Clock, Random, Pacer and the virtual-thread executor](./T12-session-wiring.md) | wiring | T11 | defaults bound; pace out of range fails startup |
| T13 | [Serve the session REST API: strategies, create, start and details](./T13-session-rest-api.md) | ports | T12 | slice test: every session code; identical 404 |
| T14 | [Stream a session's moves over SSE with Last-Event-ID replay](./T14-session-sse-stream.md) | ports | T13 | reconnect replay for running/finished/errored |
| T15 | [Sweep expired sessions and games on offset retention timers in both services](./T15-retention-sweeps.md) | app | T02, T12 | R-1 timings in both services with a fake clock |
| T16 | [Build SCR-01 on the game page: strategy pickers and Start (create, then start)](./T16-ui-start-controls.md) | ui | T13 | SCR-01 states by hand; link written after 202 |
| T17 | [Build SCR-02 live view: replay, live moves, result and reconnect](./T17-ui-live-board.md) | ui | T14, T16 | live board, result, gap-free reload by hand |
| T18 | [Show errored sessions and SCR-03 (session unavailable) on the game page](./T18-ui-errors-and-unavailable.md) | ui | T17 | error Notices + exact SCR-03 text by hand |
| T19 | [Pin engine-failure, retry and concurrency behaviour in session slice tests against WireMock](./T19-session-resilience-slice-tests.md) | tests | T14 | QG-1/QG-2/R-2 slice scenarios pass |
| T20 | [Prove a full automated game across both real services in the system test](./T20-system-test-full-game.md) | tests | T03, T14 | full games across both jars, timings, agreement |
| T21 | [Close the engine port in Docker, update CI, and document run, test and limits in the README](./T21-compose-ci-readme.md) | docs | — | 8081 unpublished, CI asserts it, README complete |

## Risks / Hard rules

- **The engine is the only authority** on board, turn and outcome. The session records only confirmed moves (AC-12) and never decides a result. The rule-based strategy checks lines only to *choose* a cell (SAD §11).
- **No shared code** between the services (project ADR-0002). Each owns its DTOs. Contract drift is caught by WireMock slice tests (T07, T13, T19) and the full-game system test (T20).
- **`domain/` has no Spring imports.** Constructor injection only. Config through `@ConfigurationProperties` in `config/` (T12, T15).
- **Errors are RFC 9457 Problem Details**, never a 200 carrying an error body. Status rule (the owner's): a business-rule error → 422, a resource-state conflict → 409, a malformed request → 400.
- **Unknown, made-up, mistyped and retention-expired session ids** get one byte-identical 404 on details, start and stream (AC-16; T13, T14, T15).
- **No operation places a move** through the session or the page (AC-17; T13, T16). The engine port is not published in Docker (T21).
- **Retry:** 5 s per move from the first failure, final attempt at the deadline, refusals never retried (ADR-0005; T06, T11).
- **Test budget:** `./gradlew build` ≤ 3 min with no container runtime (spec §6). Keep slice-test waits short (T19, T20).
- **Open items carried into tasks:** spec §8 OQ-1 (submission deadline) is still open; the breakdown assumes about one week. T01 edge case: ADR-0003 and data-model disagree on whether a `seq ≤ N` retry naming the other player counts as identical. Ask the owner before T01. The UI tasks' automated checks come from `/sdd:plan-tests` (SAD §11).
