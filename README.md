# Distributed Tic Tac Toe

Two microservices play Tic Tac Toe against each other automatically, and a web page shows each move
as it happens.

- **Game Engine Service** (port 8081): owns the board, validates moves, decides win/draw.
- **Game Session Service** (port 8080): runs the simulation, calls the engine, streams moves to the page over SSE.

## How to run

Requires a JDK (21+). Nothing else is needed: the Gradle wrapper fetches the rest.

```bash
./run.sh
```

Then open <http://localhost:8080/>. Press Ctrl+C to stop both services.

Alternative, with Docker:

```bash
docker compose up --build
```

## How to test

```bash
./gradlew build   # compile, formatting check, and all tests
./gradlew test    # tests only
```

The tests come in three tiers: unit tests for domain logic, service-level tests (the session service
runs against a stubbed engine), and system tests that boot both real services and talk to them over
HTTP. None of them need Docker.

## Design decisions

_TBD: filled in as features land. See `docs/adr/` for the foundational decisions._

## Tradeoffs

_TBD._

## What I'd add for production

- **Service discovery:** _TBD_
- **API gateway:** _TBD_
- **Persistence and recovery:** _TBD_
