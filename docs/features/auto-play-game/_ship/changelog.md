# Changelog — auto-play-game

## auto-play-game — two services play Tic Tac Toe against each other, live on one page

**What:** A viewer opens the game page, picks a strategy for X and for O (random or rule-based) and
presses **Start Simulation**. The session service creates a session, starts its game straight away and
plays it to the end in the background against the engine service. The page shows every confirmed move
live on the 3×3 board and in the move log, then the result: the winner and the winning line, or a draw.
A reload or a second tab opened from the session link shows every move so far and then continues live.
If the engine fails for good, the session ends as errored and the page says why. No move is ever made
up on a player's behalf.

**Why:** It is the hiring take-home described in [spec](../spec.md) §1. The goals in §2 come down to
three things: one press shows a whole game, every piece of state has one owner, and failures are
reported honestly. The decisions that carry it:
- [ADR-0003](../adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md): moves are
  keyed by `(gameId, seq)`, so a retry is safe. An identical retry of an applied move gets its original
  confirmation. A different cell under that number, a gap, or the other player is refused.
- [ADR-0005](../adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md): each move has a 5 s
  retry budget. Engine failures (no connection, timeout, 5xx) are retried with capped, jittered backoff.
  A rule refusal (409/422) is never retried: it ends the session at once and names the rule. A 404
  becomes "the game engine lost this game".
- [ADR-0006](../adr/0006-replay-confirmed-moves-on-every-sse-subscription.md): every SSE subscription
  first replays the confirmed moves (`Last-Event-ID` supported), then streams live.
- [ADR-0004](../adr/0004-run-each-simulation-on-its-own-virtual-thread.md): each simulation runs on its
  own virtual thread.
- [ADR-0007](../adr/0007-sweep-each-service-on-offset-retention-timers.md): finished games are kept
  for a while, then swept on retention timers.

**How to use:** Run `./run.sh` and open <http://localhost:8080/>. The API is in
[openapi.yaml](../contracts/openapi.yaml) and the SSE events are in [events.md](../contracts/events.md).

```sh
# create, start and follow a session (session service on :8080)
id=$(curl -s -XPOST localhost:8080/api/v1/sessions -H 'Content-Type: application/json' \
       -d '{"strategyX":"rule-based","strategyO":"random"}' | jq -r .id)
curl -s -XPOST localhost:8080/api/v1/sessions/$id/start
curl -N localhost:8080/api/v1/sessions/$id/events        # move… then finished / errored
curl -s localhost:8080/api/v1/sessions/$id | jq           # details + move history
```

**Operational notes:**
- Migration: none. All state is in memory (repo
  [ADR-0003](../../../adr/0003-in-memory-state.md)). A restart loses every session and
  game.
- Config:
  - `ENGINE_BASE_URL` points the session service at the engine.
  - Operator settings under `simulation.*`: the pace (default 1 s, range 0.5–2 s), the running-session
    limit (100), and the retry and retention timings.
  - In `docker compose` the engine port is not published.
- Rollback: revert the merge. There is no data to migrate back.

**Acceptance criteria delivered:**
- AC-01..AC-19, including AC-07b, AC-07c and AC-14b.
- What they guarantee:
  - one-press start, with the first move shown within 2 s and the result within 15 s;
  - no unknown strategy is accepted, and there is a limit of 100 running sessions;
  - sessions are independent of each other;
  - reconnect replays every move with no gaps or duplicates;
  - errors are reported honestly (engine unavailable, engine refused a move, engine lost the game);
  - the engine enforces the game rules and the order of move numbers, and retries are idempotent;
  - an unknown session id gets the same answer whether it never existed or has expired, and sessions
    are never listed;
  - a session plays its game only once;
  - one command starts the system and one runs the tests, with no container runtime needed.
