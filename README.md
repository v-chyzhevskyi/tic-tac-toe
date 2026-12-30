# Distributed Tic Tac Toe

Two microservices play Tic Tac Toe against each other automatically, and a web page shows each move
as it happens.

- **Game Engine Service** (port 8081): the only authority on the board. It validates numbered moves
  and decides win or draw.
- **Game Session Service** (port 8080): plays each session's game in the background, asks the engine
  to apply every move, records only the moves the engine confirmed, and streams them to the page over
  SSE. It also serves the page.

> **Reviewing this?** This README and the decision records ([`docs/adr/`](docs/adr/),
> [`auto-play-game`](docs/features/auto-play-game/adr/), [`llm-players`](docs/features/llm-players/adr/))
> are enough. The rest of `docs/features/` is working context for AI agents: specs, designs and
> contracts that let Claude Code continue the work without rediscovering decisions. You don't need
> it to review the code.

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

## Model players (optional, paid)

Besides `random` and `rule-based`, a player can use the `model` strategy: each move asks a language
model from [Together AI](https://www.together.ai/) for a cell. The page shows where every move came
from (`strategy`, `model · 1 attempt · 1.8 s`, or `fallback · … · no answer in time`) and
"#N X is thinking…" while a model player is choosing. Each model move gets one thinking budget
(10 s, at most 3 attempts, 5 s per attempt). If no usable answer arrives in time, the move is a
random empty cell, labelled as a fallback. A refused key, exhausted credit or an unavailable model
ends the game with that reason.

**Without a key nothing changes.** The page lists `model (unavailable)` as a disabled option and
reads "Model strategy unavailable: No model provider key is configured." Random and rule-based
games play as before, and no test or start-up ever calls the provider.

**With a key.** The key is read from `MODEL_PROVIDER_KEY` only. A `TOGETHER_API_KEY` already in
your shell is never picked up on its own. Type the key without echoing it, or keep it in a file
outside the repository:

```bash
read -rs MODEL_PROVIDER_KEY && export MODEL_PROVIDER_KEY
./run.sh                    # or: docker compose up --build

# or, from an env file outside the repository holding MODEL_PROVIDER_KEY=<your key>:
set -a; . ~/.config/tictactoe/model.env; set +a
```

Compose passes `MODEL_PROVIDER_KEY` to the session service only. The key is never logged, shown,
or written to a file by the services. Every call costs money, so **set a spend cap with the
provider as well**: a game asks for at most 27 answers, and at most 5 games with a model player
run at once.

**The offered language models** are `model.offered` (in display order) and `model.default` in
`session-service/src/main/resources/application.yml`. You can replace them without editing that
file, for example `MODEL_OFFERED=org/model-one,org/model-two MODEL_DEFAULT=org/model-one ./run.sh`.
Every offered model must support structured output (a JSON schema in `response_format`): the cell
is asked for as `{"cell": n}` and read strictly. Every request also turns thinking off
(`"reasoning": {"enabled": false}`). A thinking model would otherwise spend the whole answer budget
on reasoning and never reach the cell. The provider is only ever asked for an offered
model. A crafted request naming another model is refused.

**Limits you may only lower** (start-up refuses a value outside its range, naming the setting):

| Setting | Default | Allowed |
|---|---|---|
| `model.attempts` | 3 | 1–3 |
| `model.thinking-time` | 10s | 1s–10s |
| `model.attempt-limit` | 5s | 1s–10s, and not above the thinking time |
| `model.session-limit` | 5 | 1–5 sessions with a model player at once |

**Diagnosing a live provider.** If every model move falls back, the WARN lines name the cause of
each attempt (`unusable answer`, `no answer in time`, `temporary RATE_LIMITED`, `empty content
(finish_reason=length)`). For the raw exchange, turn on DEBUG for the connector:

```bash
LOGGING_LEVEL_COM_TICTACTOE_SESSION_ADAPTERS_OUT_MODEL=DEBUG \
LOGGING_LEVEL_COM_TICTACTOE_SESSION_APP_MODELSTRATEGY=DEBUG ./run.sh
```

DEBUG logs the prompt, every response status and body (cut at 2048 characters, with any run of the
key redacted) and the reason each answer was unusable. It is off by default because raw model and
provider text stays out of normal logs (AC-16). Turn it off again after diagnosing.

A wrong `model.base-url` also yields 404 from whatever answers there, which reads as "The chosen
language model is not available to this key." Check the URL before suspecting the key.

## How to test

```bash
./gradlew build   # compile, formatting check, and all tests
./gradlew test    # tests only
```

One command runs every tier, with no Docker:

| Tier | What it covers |
|---|---|
| Unit | Domain rules and use cases in plain JUnit: move validation, win/draw, strategies, the retry budget, the session lifecycle, retention. |
| Service slice | Each service booted on a random port. The session service runs against a WireMock engine that can fail, refuse, lose a game or drop a confirmation: outages are retried within the budget, refusals end the session at once, 20 parallel sessions never mix moves, and exactly 100 sessions are accepted at once. A loopback stub model provider covers every provider status, the thinking budget, the 27-call worst case, the model-session limit, shutdown mid-thinking and key confidentiality. |
| Page component | The real `index.html` in headless Chromium (Playwright), against a scripted session API and SSE stream: start, live moves, result, reconnect, errors, and the "session unavailable" view. |
| System | Both real jars as processes: full games at the default pace, first move within 2 s, a game within 15 s, live delay p95 ≤ 500 ms, and the session's view equals the engine's. A model against model game against a loopback stub provider. |

No test reaches the real model provider: the test JVMs drop every `MODEL_*` variable, resolve the
provider's host to an unroutable address, and refuse to start a context whose `model.base-url` is
not on loopback. CI runs the suite a second time with a dummy `MODEL_PROVIDER_KEY` set and expects
the same results.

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

Every path also answers without the `/api/v1` prefix. That gives the endpoints exactly as the
assignment writes them:

| Assignment | Same as | Service |
|---|---|---|
| `POST /games/{gameId}/move` | `POST /api/v1/games/{gameId}/moves` | engine (8081) |
| `GET /games/{gameId}` | `GET /api/v1/games/{gameId}` | engine (8081) |
| `POST /sessions` | `POST /api/v1/sessions` | session (8080) |
| `POST /sessions/{sessionId}/simulate` | `POST /api/v1/sessions/{sessionId}/start` | session (8080) |
| `GET /sessions/{sessionId}` | `GET /api/v1/sessions/{sessionId}` | session (8080) |

A whole game from the command line (with `./run.sh`; Docker does not publish the engine):

```bash
curl -X POST localhost:8080/sessions                        # no body: X rule-based, O random
curl -X POST localhost:8080/sessions/<sessionId>/simulate   # 202: the game plays in the background
curl localhost:8080/sessions/<sessionId>                    # state, board, moves and the gameId
curl localhost:8081/games/<gameId>                          # the engine's own view of that game
```

Three choices to know about:

- `simulate` returns at once and the game plays on at about one move a second, so the page can show it
  live. Poll the session, or follow its events, for the result.
- The session and the engine's game have separate ids. The game is created when the simulation starts,
  and the session details show its `gameId`.
- `seq`, the move number, is optional. Without it the engine takes the move as the next one, but then a
  resend after a timeout is not recognised as a repeat. The session service always sends it.

**Engine service (8081):**

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/games` | Create an empty game |
| POST | `/api/v1/games/{id}/moves` | Submit a move, for example `{"player":"X","cell":{"row":0,"col":0},"seq":1}`. Returns the board and status |
| GET | `/api/v1/games/{id}` | The game: board, status, winner and moves |

**Session service (8080)**, the only one the page uses:

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/strategies` | Strategies on offer (`random`, `rule-based`, and `model` with a key), plus the model strategy's availability and offered language models |
| POST | `/api/v1/sessions` | Create a session with a strategy for X and O (default: `rule-based` and `random`), and a language model for each model player |
| POST | `/api/v1/sessions/{id}/start` | Start its game in the background (202) |
| GET | `/api/v1/sessions/{id}` | The session: state, confirmed moves, board, result or error |
| GET | `/api/v1/sessions/{id}/events` | SSE: one `move` per confirmed move, then `finished` or `errored`. Honours `Last-Event-ID` |

Errors are RFC 9457 Problem Details. The full contract is in
[`docs/features/llm-players/contracts/openapi.yaml`](docs/features/llm-players/contracts/openapi.yaml)
(it extends [`auto-play-game`'s](docs/features/auto-play-game/contracts/openapi.yaml)).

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
- **Horizontal scaling:** today each service is a single instance, and three things tie it to one
  process: in-memory state, the simulation loop running inside the session service, and per-process
  limits. To run several instances of each:
  - *Engine:* with games in the shared store, every instance is stateless. Two instances racing on
    one move are settled by a unique `(gameId, seq)` key instead of `ConcurrentHashMap.compute`. The
    loser reads the stored move and replays its confirmation, exactly as an identical retry does
    now, so any instance behind a plain load balancer can take any call.
  - *Session simulations:* exactly one instance drives each running session, under a lease (owner
    plus expiry, renewed by heartbeat, for example a row claimed with `SELECT … FOR UPDATE SKIP
    LOCKED`). If an instance dies, its lease expires and another instance resumes from the last
    confirmed `seq`. The engine's replay of an applied move makes the overlap safe.
  - *Live view (SSE):* a viewer can be connected to any instance. Each confirmed move is published
    to a channel (Postgres `LISTEN/NOTIFY`, Redis pub/sub or a broker), and every instance's
    `SessionFeed` relays it to its own subscribers. Replay comes from the store, and `Last-Event-ID`
    already prevents gaps on reconnect. Sticky routing by session id is the simpler interim step.
  - *Limits:* the running-session limit (100) and the model-session limit (5) are atomic counters
    inside one process. With N instances they would allow N times as much, and the model limit is
    the spend cap. They become one shared counter or semaphore, reserved atomically at create as
    now, and released when the session ends or its lease expires.
  - *Retention sweeps:* each instance sweeps on its own timer. With a shared store a sweep runs on
    one instance at a time (a scheduler lock) or is made idempotent.
- **A thinner session service:** today it issues sessions and also runs every game, with the
  auto-play loop, strategies, model calls, engine retries, limits and SSE. In production I'd shrink
  it to issuing and checking a session token (opaque, short-lived, bound to one game). The rest moves
  out:
  - a *match runner* holds the auto-play loop, the strategies and the retries to the engine, and
    claims running games under the lease described above. It is the only service that holds the
    model provider key and calls the provider;
  - live moves reach the page from the channel the runner publishes to. The page shows the token,
    and an edge or stream endpoint relays the moves.

  Why split: the two jobs load the system very differently. Issuing a token is cheap and short. A
  game is long-lived, waits on I/O and costs money once a model plays. Split, each scales on its
  own, a slow or failing provider cannot hold up starting a session, and the paid key sits in one
  place. Why not now: the assignment defines the Game Session Service as the one that "automates
  moves for both players by coordinating with the Game Engine Service", and at this scale a third
  service adds deployment and operational cost without a matching gain.
- **Service discovery:** not needed for two services with one fixed engine URL
  (`ENGINE_BASE_URL`). It earns its keep once the engine runs as several instances that come and
  go; then the platform's DNS-based discovery (or a client-side registry) replaces the static URL.
- **API gateway:** the page talks to one service, and the engine is internal. A gateway becomes
  worthwhile with several public services, or to centralize TLS, authentication and rate limiting.
- **Operations:** metrics and tracing across the session → engine call, alerts on errored sessions
  and retry exhaustion, and fallback rate and provider latency for model players.
