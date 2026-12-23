---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["candidate (implementing engineer)", "Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
---

# Test plan — auto-play-game

Two independent services play Tic Tac Toe automatically: the engine is the only authority on board and outcome, the session service plays each session's game in the background and mirrors only confirmed moves, and one static page shows the game live, catches up after a reconnect, and reports failures honestly (spec §1–§2; `sad.md` `target_surfaces: [backend-service, web-frontend]`).

## Levels

How each generic level maps onto this repository. Every level runs under the single documented test command, with no container runtime (spec §6 Reviewer setup, AC-19). `implement` picks the concrete runner for each level from what the repo already uses.

| Level | Scope | Strategy (generic — no tool names) |
|---|---|---|
| Unit | Pure logic in `domain/` and `app/` of either service: the Game aggregate and its ordered move checks, the Session state machine, strategies, the retry budget, the session feed, use cases against fake ports. | In-memory, no I/O, no framework context. Fake clock, seeded randomness, fake engine port where a use case needs one. |
| Integration | One service booted on a random port (the "service slice"), exercised over real HTTP / SSE, with its real in-memory repositories. | The only datastore is the in-process in-memory repository (project ADR-0003), used for real and never mocked. For the session service the engine — a different participant, not a store it owns — is a stubbed HTTP server whose canned responses are checked by the contract tier. |
| Contract | The engine API and the session API as published in `contracts/openapi.yaml`, and the SSE events in `contracts/events.md`. The services share no code (project ADR-0002), so this is the only guard against DTO drift. | Validate each service's real responses (including Problem Details bodies) and every SSE event against the published schema; validate the session tests' canned engine responses against the same engine schema. No hand-rolled shapes. |
| E2E | Both real built services started as processes, exercised over HTTP and SSE (`system-tests/`). | Processes started once per suite on free ports, killed after it. Each test uses its own sessions. |
| Load | NFR validation for the numeric §6 rows (see "NFR validation"). | The load tool already in your repo — here the test suite itself, driving concurrent requests in-process — or e.g. k6 or Locust. Runs inside the single test command (owner decision, 2026-12-22). |
| Component | The game page (`static/index.html`, inline JS) in a headless browser, against a session service whose SSE stream and REST answers are scripted, one scripted sequence per state in `screens.md` (SCR-01..03). | Render the real page; drive it with scripted events; assert the visible board, move log, status lines and notices. No engine. |
| Visual-regression | <!-- N/A: one static page; appearance is not part of any acceptance criterion; baseline images are brittle across OS font rendering (owner decision, 2026-12-22) --> | — |
| E2E-through-UI | A user-story flow driven through the real page in a headless browser against both real services; the script is the flow in `ux-flows.md`. | Same processes as E2E; one browser per suite, a fresh page per test. |


> **Not built — owner decision (2026-12-22, at code review).** Three planned tiers never became tasks and are dropped for this take-home; the rows that name them below stay as the original plan:
> - **Contract** (AC-15 contract row; the "canned engine responses are checked by the contract tier" clause of Integration). Instead: the slice and system tests assert the real wire shapes field by field, and `contracts/api-sync-report.md` reconciles the contract with the code by hand. Risk: DTO drift between the two services is caught only by the system test, not by schema validation.
> - **E2E-through-UI** (AC-01, AC-05, AC-16, AC-19 rows). Instead: every SCR state is covered by a component test that drives the real `index.html` against a scripted server, and `system-tests/` plays full games across both real services over HTTP and SSE. The real page against both real services is checked by hand with `./run.sh`.
> - **AC-14b over HTTP** (the AC-14b integration row). Instead: the unit test races identical and different submissions through the real atomic repository many times; the HTTP layer adds no shared state on top of it.

## AC coverage

One row per test. An AC that fans out to several levels has one row per level. Levels were confirmed per AC with the owner (2026-12-22).

| AC (spec.md §5) | Test name (intent-based) | Level | Expected outcome |
|---|---|---|---|
| AC-01 happy path | rule-based strategy prefers win, then block, then centre, then corner, then any empty cell | unit | On boards built for each priority, the strategy picks the cell of the highest applicable priority. |
| AC-01 happy path | random strategy always picks an empty cell | unit | Over many seeded runs on partly filled boards, every pick is an empty cell. |
| AC-01 happy path | start creates and starts a session without waiting for the game | integration | Create then start both answer promptly; the session is running; the first move event arrives within 2 seconds. |
| AC-01 happy path | one start plays a first confirmed move within two seconds across both services | e2e | With the real engine, the first confirmed move is streamed within 2 seconds of start. |
| AC-01 happy path | pressing start on the page follows the new session and shows its first move | e2e-through-UI | After choosing rule-based for X and random for O and pressing Start, the page moves to the following view and the first move appears within 2 seconds (Flow US-01). |
| AC-02 error | unknown strategy is refused before a session exists | unit | The create use case refuses the name, returns the offered strategies, and writes nothing to the repository. |
| AC-02 error | create with an unknown strategy is refused and lists the available strategies | integration | Refused as a business-rule error naming the available strategies; no session exists afterwards; the engine is never called. |
| AC-02 error | page shows the available strategies when start is refused for an unknown strategy | component | A notice names the available strategies, the page stays on SCR-01, the pickers are refilled, and Start is enabled again. |
| AC-03 domain invariant | the 101st session is refused and a finished session frees its slot | unit | With 100 created-or-running sessions the next create is refused; after one finishes or errors, the next create is accepted. |
| AC-03 domain invariant | start at the running-session limit is refused with a try-again message | integration | Refused with "too many games are running, try again shortly"; no session is created. |
| AC-03 domain invariant | page tells the viewer too many games are running | component | On SCR-01 the notice reads "Too many games are running. Try again shortly." and Start is enabled again; on SCR-02 the page keeps following session A unchanged. |
| AC-03 domain invariant | concurrent starts never exceed the running-session limit | load | See scenario L2: exactly 0 accepted at 100 held, exactly 1 accepted at 99 held. |
| AC-04 domain invariant | twenty parallel sessions never mix moves | integration | Each session's stream carries only its own game's moves, and every session plays to its result. |
| AC-04 domain invariant | a second session started mid-game plays independently across both services | e2e | Both games reach a result; each session's move log equals its own game's board in the engine. |
| AC-04 domain invariant | pressing start again switches the page to the new session | component | Session A's stream closes, the link names session B, the board and log are cleared, and late events of A are never drawn. |
| AC-05 happy path | a full automated game streams every confirmed move in order and ends in a result | e2e | Move events carry move numbers 1..N with no gap or duplicate; the final event is a win naming the winner and winning line, or a draw; the whole game takes ≤ 15 seconds at the default pace. |
| AC-05 happy path | page draws each move, the move log and the result | component | Each move fills its cell and adds "#N player → row, col" to the log in order; the status reads in progress until the end; a win highlights the winning line and names the winner, a draw says so; nothing is drawn after the end. |
| AC-05 happy path | a game started on the page plays to its result on the page | e2e-through-UI | After Start, the page shows the moves one by one and ends on a win or a draw (Flow US-02). |
| AC-06 happy path | every subscriber sees moves 1..N exactly once whenever it joins | unit | With moves published while subscribers join at random points over many interleavings, each subscriber receives 1..N exactly once, in order. |
| AC-06 happy path | reconnect with the last seen move replays only what was missed | integration | For a running session: the missed moves, then live moves. For a finished session: the missed moves, the finished event, and the stream closes. For an errored session: the missed moves, the same errored event, and the stream closes. |
| AC-06 happy path | page catches up after a reload or a dropped connection | component | A duplicate move number is ignored; while reconnecting the page says the connection was lost and leaves the board as it is; a reload with the session link follows the same session and never starts it again; a finished or errored session shows its final view with no further updates. |
| AC-06 happy path | streamed events match the published event schema | contract | Every move, finished and errored event matches `contracts/events.md` (event id = move number, fields, stream closes after a final event). |
| AC-07 error | retry budget ends five seconds after the first failed attempt | unit | With a fake clock, no attempt starts after the deadline; backoff grows and never exceeds its cap; the budget is spent at exactly the deadline. |
| AC-07 error | an engine outage longer than the budget ends the session as errored | integration | For each failure kind (no connection, no answer within the call timeout, an internal engine failure) lasting ≈ 7 s mid-game, an errored event "the game engine is unavailable" arrives ≤ 10 s after the first failed attempt, and no move event exists for the unconfirmed move. |
| AC-07 error | page shows the engine is unavailable and keeps the last confirmed board | component | The notice reads "The game engine is unavailable.", the simulation state reads errored, the board stays at the last confirmed move, and the stream is closed. |
| AC-07b error | a refused move ends the session without asking the strategy again | unit | With a fake engine port that refuses under a rule, the strategy is asked once for that move number, the session ends errored naming the rule, and the move is not recorded. |
| AC-07b error | an engine refusal is never retried and names the broken rule | integration | When the stubbed engine refuses under a move-number rule or a game rule, the engine receives exactly one call for that move number and the errored event carries the rule's plain-language text. |
| AC-07b error | page names the broken rule | component | The notice shows the rule text; the board stays at the last confirmed move. |
| AC-07c error | start succeeds while the engine is down and the session then errors | integration | Create and start succeed and the session is running; once the budget is spent an errored event "the game engine is unavailable" arrives and no move event was ever sent. |
| AC-07c error | page shows the engine is unavailable with no move | component | The page goes from "waiting for the first move" to the engine-unavailable notice with an empty board and an empty move log. |
| AC-08 error | a final attempt at the deadline absorbs an outage of up to five seconds and the budget resets per move | unit | With a fake clock, an outage ending just before the deadline is recovered by the deadline attempt; after a confirmed move the next move gets a fresh budget. |
| AC-08 error | a brief engine outage is invisible and loses or doubles no move | integration | With a ≈ 3 s outage, and with an outage ending just before 5 s, the game reaches its result, no errored event is sent, and move numbers run 1..N with no gap or duplicate. |
| AC-09 cross-context | the engine reports an unknown game as not found | integration | A move or a read for an unknown game id is refused as an unknown game. |
| AC-09 cross-context | a game lost by the engine ends the session as "the game engine lost this game" | integration | When the stubbed engine no longer knows the game mid-game, the session ends errored with "the game engine lost this game", without retry. |
| AC-09 cross-context | page says the engine lost this game, never "not found" | component | The notice reads "The game engine lost this game."; the words "not found" appear nowhere on the page. |
| AC-10 error | occupied, off-board and out-of-turn moves are refused and leave the board unchanged | unit | Each case is refused with its rule named; board, turn and status are unchanged. |
| AC-10 error | illegal moves are refused over the engine API with the rule named | integration | Each case is refused as a game-rule error (not as a malformed request) naming the rule; a read of the game shows the same board. |
| AC-11 domain invariant | a move after the game is over is refused but a retry of an applied move is replayed | unit | A move numbered above the last confirmed one after a win or draw is refused as "game is already over"; an identical retry of the game-ending move gets its original confirmation (the retry check runs before the game-over check — feature ADR-0003). |
| AC-11 domain invariant | moves after the game is over are refused over the engine API | integration | Same outcomes over HTTP; a read afterwards shows the same board and outcome. |
| AC-12 cross-context | the session records only confirmed moves and stops at the engine's result | unit | A move enters the history only with an engine confirmation; the game status is taken from the engine; the simulation state is separate; after a win or draw the session is finished and the strategy is never asked again. |
| AC-12 cross-context | session details and stream never show an unconfirmed move | integration | While the stubbed engine has not answered a move, neither the details nor the stream show it; after the result no further engine call is made. |
| AC-12 cross-context | session and engine agree after every game across both services | e2e | After each game, the session's details and the engine's view show the same board and game status. |
| AC-13 domain invariant | an identical retry of an applied move returns the original confirmation | unit | Retrying move K ≤ N with the same cell returns the board and status as right after K and changes nothing; recording the same move number twice in a session adds it once. |
| AC-13 domain invariant | an identical retry over the engine API is applied once | integration | Two identical submissions of the same move return the same confirmation and the board holds one mark. |
| AC-13 domain invariant | a move whose confirmation was lost to a timeout is recorded exactly once | integration | The stubbed engine answers the first attempt after the call timeout and the retry with the original confirmation; the session history and the stream hold move K exactly once. |
| AC-14 domain invariant | a different cell under an applied move number, or a gap, is refused | unit | Both are refused under "each move number is accepted once and in order"; a move naming the other player for its number is refused as out of turn; the board is unchanged. |
| AC-14 domain invariant | out-of-order and conflicting moves are refused over the engine API | integration | Refused as a conflict with the game's state (move number) or a game-rule error (turn), with the rule named; the board is unchanged. |
| AC-14b domain invariant | two simultaneous submissions of the next move leave exactly one mark | unit | Over many repetitions with both threads released together: identical submissions both get the same confirmation; different submissions — one applies, the other is refused under the ordering rule; the board holds one mark. |
| AC-14b domain invariant | parallel submissions over the engine API leave exactly one mark | integration | Same outcomes over HTTP; a read of the game shows exactly one mark for that move number. |
| AC-15 happy path | session details and the engine's game view carry every required field | integration | Session details show strategies, simulation state, the engine game id, board, game status and full ordered history for created, running, finished and errored sessions; the engine view shows board, status and last move number. |
| AC-15 happy path | both services' responses match the published API contract | contract | Every operation's real responses in both services, including Problem Details bodies, match `contracts/openapi.yaml`; the session tests' canned engine responses match the engine part of the same document. |
| AC-15 happy path | a reviewer sees the same game in the session and in the engine | e2e | After a game, fetching the session's details and the engine's game by its id shows the same board and game status. |
| AC-16 authorization | unknown, made-up and expired session identifiers get one identical answer | integration | For details, live stream and start, the answer for a random identifier, a non-identifier string and a session removed by retention (fake clock + sweep) is identical apart from the identifier and reveals no other session's data; asking for the session collection returns no list. |
| AC-16 authorization | page shows one "session unavailable" view for an unknown link | component | SCR-03 shows the single message, no other session's data, and "start a new game" leads to SCR-01. |
| AC-16 authorization | opening a made-up session link on the page shows the unavailable view | e2e-through-UI | Against both real services, a made-up link lands on SCR-03 (Flow US-09). |
| AC-17 authorization | the session service offers no way to place a move | integration | Any attempt to place a move through the session API, by any method on the session or its moves, is refused; details and board are unchanged; the stubbed engine receives no extra move. |
| AC-17 authorization | the page offers no move control and ignores cell clicks | component | Clicking a cell sends no request and changes nothing; no control for placing a move exists on the page. |
| AC-18 domain invariant | only a created session can be started | unit | Starting from running, finished or errored is refused with "a session plays its game only once"; state and history are unchanged. |
| AC-18 domain invariant | a second start of a session is refused and creates no second game | integration | Refused as a conflict with the session's state; the engine receives no second create; two simultaneous starts of one created session — exactly one accepted. |
| AC-19 happy path | the single test command plays a full automated game across both real services | e2e | Both built services start as processes, a full game reaches its result, and the whole suite passes without a container runtime. |
| AC-19 happy path | the documented start command serves a page that plays a game to its result | e2e-through-UI | Against processes started as the documented start command starts them, the page opens and Start plays a game to its result. |

## Edge cases / error paths

Every error and authorization AC (AC-02, 03, 07, 07b, 07c, 08, 09, 10, 11, 13, 14, 14b, 16, 17, 18) has its own rows above. The boundary and failure cases below are additional rows `implement` turns into tests at the level named.

- Create with a body that is not JSON (integration) → expected: refused as a malformed request; no session; the engine is not called.
- Create with no body or without a strategy (integration) → expected: created with the default strategies, X = rule-based and O = random.
- The assignment's own endpoints, without the `/api/v1` prefix and without move numbers (integration, system) → expected: they play a full game with the same rules and errors.
- A session identifier that is not in identifier form on details, live stream or start (integration) → expected: the same answer as for an unknown session (AC-16).
- The engine rejects the session's move request as malformed (integration) → expected: the session ends errored at once, no retry, no move shown. Owner decision 2026-12-22, closing a gap in feature ADR-0005, which classifies only the other refusals.
- The budget resets after each confirmed move: a ≈ 4 s outage before move 3 and another before move 6 (integration) → expected: the game finishes; no errored event.
- Each failure kind is retried: no connection, no answer within the read timeout, an internal engine failure (integration) → expected: each is retried within the budget and none ends the session early.
- An outage that ends just after the deadline (unit + integration) → expected: the session ends errored "the game engine is unavailable"; no attempt starts after the deadline.
- A move to a cell outside the board (integration, engine) → expected: refused as a game rule, not as a malformed request (contract note on the cell schema).
- A move with a move number below 1 (integration, engine) → expected: refused as a malformed request.
- A ninth move that completes a line (unit) → expected: a win, not a draw.
- Retention, with a fake clock in both services (integration) → expected: a finished or errored session is viewable at 15 minutes and gone by 30 minutes; a created session never started is gone after 15 minutes; the engine game is present at least as long as its session; a running session is never removed; a removed session answers as unknown (AC-16).
- Subscribing to an already finished or errored session (integration) → expected: the full replay, the final event, then the stream closes.
- A freed limit slot (integration) → expected: once a session finishes or errors, a new Start is accepted.
- The page cannot load the strategy list (component) → expected: a "couldn't start the game" notice and Start stays disabled.
- Start fails on the network, or start answers that the session is unknown or already started (component) → expected: "Couldn't start the game." plus the problem detail when there is one; the page stays where it was and the link is not changed.

## Test data

- Seed strategy:
  - Builders: a game from a list of moves (any position, including won, drawn and one-move-from-end); a session in each simulation state; a confirmation as the engine would send it.
  - A scripted test strategy that plays a fixed sequence of cells, for deterministic wins and draws; seeded randomness for the random strategy.
  - A fake clock for the retry budget, retention and timing checks; a test pacer in slices, so the default pace of ≈ 1 s per move is exercised only in E2E, E2E-through-UI and load L4.
- Integration dependency:
  - Each service's own store is its in-memory repository (project ADR-0003), used for real in every slice and never mocked; it is in-process, so no container is spun up (spec §6 Reviewer setup).
  - The engine, seen from the session service, is a separate participant: stubbed in session slices, with its canned responses held to the published engine contract by the contract tier, and real in E2E.
- Cleanup boundary:
  - Per test in unit and integration: the engine stub reset, fresh identifiers, the in-memory repositories cleared; a fresh service context for test classes that change configuration (running-session limit, retention clock).
  - Per suite in E2E: processes started once on free ports and stopped after the suite; tests never share a session.
  - Browser tiers: one browser per suite, a fresh page per test.

## NFR validation (load)

All scenarios run inside the single test command (owner decision 2026-12-22), using the load tool already in your repo — the test suite driving concurrent requests in-process — or e.g. k6 or Locust. Thresholds are quoted from spec §6. Rates and durations are this plan's assumptions, because §6 sets thresholds, not load shapes.

- **L1 — Start responsiveness p95 ≤ 300 ms** → scenario: 100 Starts (create + start) at ≈ 20 per second for 5 s against the session service with a stubbed engine. Assert: p95 latency of create + start ≤ 300 ms, and 0 failed Starts.
- **L2 — Concurrency: ≤ 100 created-or-running sessions, the 101st Start refused** → scenario: hold 100 sessions running (the stubbed engine stalls), then fire a burst of 20 simultaneous Starts within 1 s. Repeat with 99 held. Assert: exactly 0 accepted at 100 held; exactly 1 accepted at 99 held; no session exists for any refused Start; after one session finishes, the next Start is accepted.
- **L3 — Concurrency: 0 cross-session move mixing with 20 parallel sessions** → scenario: 20 sessions started together and run to completion (≈ 15 s) against the stubbed engine. Assert: 0 moves of one session in another's stream or history, and 20 of 20 reach a result.
- **L4 — Live delay p95 ≤ 500 ms; game duration ≤ 15 s; first move ≤ 2 s** → scenario: 20 parallel games across both real services at the default pace, for their full duration (≤ 15 s each). Assert:
  - p95 of (event received − engine confirmation time) over all move events ≤ 500 ms;
  - every game ≤ 15 s from Start to result;
  - every first move ≤ 2 s;
  - median game duration between 5 and 15 s (spec §7 Demo pacing).
- **Retry tolerance** (5 s budget; errored ≤ 10 s after the first failed attempt) is a timing bound, not a load, and is verified by the AC-07 / AC-08 integration rows.
- **Reviewer setup** (full suite ≤ 3 min, no container runtime) is a CI job-duration check; see CI placement.

## CI placement

- **On every PR:** all levels — unit, contract, integration, e2e, component, e2e-through-UI and load L1–L4 — through the single documented test command. AC-19 requires one command to run everything, including a full game across both services.
- **Budget:** the whole suite ≤ 3 minutes on a runner without a container runtime (spec §6 Reviewer setup). If the budget is breached, the browser tiers (component, e2e-through-UI) and L4 are the first to move to a scheduled job. That move needs an explicit owner decision, because it weakens AC-19.
- **Pre-release (before submission):** the full automated game test repeated 20 times in a row must pass 20 of 20 (spec §7 Full-game test stability).
- This is advice, not pipeline config; `implement` (task T21) and the repo's CI own the real wiring.
