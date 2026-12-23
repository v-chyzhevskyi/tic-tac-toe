# Distributed Tic Tac Toe

Two microservices play Tic Tac Toe against each other automatically, and a web page shows each move
as it happens.

- **Game Engine Service** (port 8081): the only authority on the board. It validates numbered moves
  and decides win or draw.
- **Game Session Service** (port 8080): plays each session's game in the background, asks the engine
  to apply every move, records only the moves the engine confirmed, and streams them to the page over
  SSE. It also serves the page.

## How to run

Prerequisite: a JDK 21. The Gradle wrapper fetches the rest; on Linux, see the one extra step below.

On Linux, run `./gradlew :session-service:installPlaywrightBrowsers` once before the first test run:
the page tests use a headless Chromium, and this installs it together with the system libraries it
needs. Those libraries come from `apt`, so this step needs sudo (or root) and a Debian or Ubuntu system.
On macOS and Windows the first test run downloads it by itself.

```bash
./run.sh
```

Open <http://localhost:8080/>, pick a strategy for X and for O, and press **Start Simulation**. The
page shows each confirmed move about once a second, then the result. The page link
(`?session=<id>`) can be reloaded or opened in another tab: it replays the moves so far and then
continues live. Press Ctrl+C to stop both services.

With Docker instead:

```bash
docker compose up --build
```

Only the session service is published (8080). The engine is reachable only inside the compose
network, so every move goes through the session. To look at the engine's own view of a game, take
the `gameId` from `GET http://localhost:8080/api/v1/sessions/<sessionId>` and ask the engine from
inside its container (the image has no curl):

```bash
docker compose exec engine bash -c 'exec 3<>/dev/tcp/localhost/8081 &&
  printf "GET /api/v1/games/<gameId> HTTP/1.0\r\n\r\n" >&3 && cat <&3'
```

## How to test

```bash
./gradlew build   # compile, formatting check, and all tests
./gradlew test    # tests only
```

One command runs every tier, with no Docker:

| Tier | What it covers |
|---|---|
| Unit | Domain rules and use cases in plain JUnit: move validation, win/draw, strategies, the retry budget, the session lifecycle, retention. |
| Service slice | Each service booted on a random port. The session service runs against a WireMock engine that can fail, refuse, lose a game or drop a confirmation: outages are retried within the budget, refusals end the session at once, 20 parallel sessions never mix moves, and exactly 100 sessions are accepted at once. |
| Page component | The real `index.html` in headless Chromium (Playwright), against a scripted session API and SSE stream: start, live moves, result, reconnect, errors, and the "session unavailable" view. |
| System | Both real jars as processes: full games at the default pace, first move within 2 s, a game within 15 s, live delay p95 ≤ 500 ms, and the session's view equals the engine's. |

The first run downloads Playwright's headless Chromium (about 150 MB, cached in the user's home
folder afterwards), so it needs network once. `./gradlew :session-service:installPlaywrightBrowsers`
fetches it ahead of time.

## Shortcuts with `just` (optional)

If you have [`just`](https://github.com/casey/just) installed, the `justfile` wraps the commands above.
Nothing needs it: every recipe runs a command from this README.

| Recipe | Runs |
|---|---|
| `just` / `just check` | `lint`, then `test`: the gate to pass before opening a pull request |
| `just install` | `./gradlew assemble` |
| `just test` | `./gradlew test` |
| `just lint` | `./gradlew spotlessCheck compileTestJava` |
| `just fmt` | `./gradlew spotlessApply` |
| `just run` | `./run.sh` |
| `just up` | `docker compose up --build` |

## API

The page uses the session service only:

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/strategies` | Strategies on offer (`random`, `rule-based`) |
| POST | `/api/v1/sessions` | Create a session with a strategy for X and O |
| POST | `/api/v1/sessions/{id}/start` | Start its game in the background (202) |
| GET | `/api/v1/sessions/{id}` | The session: state, confirmed moves, board, result or error |
| GET | `/api/v1/sessions/{id}/events` | SSE: one `move` per confirmed move, then `finished` or `errored`. Honours `Last-Event-ID` |

Errors are RFC 9457 Problem Details. The full contract is in
[`docs/features/auto-play-game/contracts/openapi.yaml`](docs/features/auto-play-game/contracts/openapi.yaml).

## Design decisions

- **The engine is the only authority.** The session never computes a board or a result; it records
  only the engine's confirmations. The page draws only those.
- **Numbered moves make retries safe.** Each move carries `seq` (1..9, X odd, O even). Sending the
  identical move again returns its original confirmation; a different cell under an applied number,
  or a gap, is refused (409); an illegal move is refused (422). So a timeout can neither double a
  mark nor fail a healthy game.
- **Bounded retry.** An engine call that fails (timeout, connection error, 5xx) is retried with
  jittered exponential backoff for up to 5 s from the first failure; then the session ends as
  `errored` with "The game engine is unavailable." A refusal is never retried.
- **Each game runs on its own virtual thread**, paced at 1 s per move by default
  (`simulation.pace`, 0.5–2 s).
- **SSE with replay.** Every subscription replays the confirmed moves so far, then continues live,
  so a reload or a dropped connection catches up without a gap.
- **Two independent services, no shared code** (each owns its DTOs), each in a light hexagonal
  layout. Decisions are recorded in [`docs/adr/`](docs/adr/) and
  [`docs/features/auto-play-game/adr/`](docs/features/auto-play-game/adr/).

## Limits and tradeoffs

- **No durability.** State is in memory; a restart of either service loses every session and game.
- **Running-session limit:** at most 100 sessions created or running at once; the 101st Start is
  refused with "Too many games are running. Try again shortly."
- **Retention:** a finished or errored session is kept 20 min, a never-started one 15 min; an engine
  game 25 min after its last activity (always longer than its session).
- **The engine port is open in the local run.** With `./run.sh` the engine listens on
  localhost:8081, so a move could bypass the session. The move-number rules refuse it, or the
  affected session ends as errored; the board is never silently corrupted. The Docker run does not
  publish the engine.
- **No authentication.** Unguessable session ids are the only protection, which is enough for a
  local demo.
- **Two rule-based players always draw.** That is the nature of the game.

## What I'd add for production

- **Persistence and recovery:** keep games and sessions in a database behind the existing repository
  ports (the engine's `(gameId, seq)` move log is append-only and maps directly to a table with that
  key). On restart the session service would find `running` sessions and resume each from its last
  confirmed `seq`: the engine already replays an applied move, so resuming is safe. The SSE replay
  then works unchanged from stored moves.
- **Service discovery:** not needed for two services with one fixed engine URL
  (`ENGINE_BASE_URL`). It earns its keep once the engine runs as several instances that come and
  go; then the platform's DNS-based discovery (or a client-side registry) replaces the static URL.
- **API gateway:** the page talks to one service, and the engine is internal. A gateway becomes
  worthwhile with several public services, or to centralize TLS, authentication and rate limiting.
- **Operations:** metrics and tracing across the session → engine call, alerts on errored sessions
  and retry exhaustion, and a shared store for sessions so the session service can scale out.
