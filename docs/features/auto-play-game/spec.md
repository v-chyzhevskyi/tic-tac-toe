---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-22"
feature_size: "M"
---

# Spec — auto-play-game

> **Glossary:** [CONTEXT](../../../CONTEXT.md) (project-wide; no feature-level CONTEXT.md)
> **Reference module / docs / channels used:** [`docs/idea-brief.md`](../../idea-brief.md), [`docs/architecture-map.md`](../../architecture-map.md), and the take-home assignment document supplied by the owner (Backend Engineer home assignment; not committed to the repo).

## 1. Context

The owner is building a hiring take-home: a Tic Tac Toe game that two cooperating services play against each other automatically, while a single page shows the game as it unfolds. The primary audience is the **hiring reviewer**, who reads the code, README and tests and runs the system once, usually in one sitting; in the role of **demo viewer** the same person picks a strategy for each **automated player**, presses Start and watches. The assignment's literal "simulate until the game concludes" finishes almost instantly, so a naive build leaves the "real-time" board with nothing live to show — and every hidden failure (a doubled mark, a stuck board, a silently substituted move) is exactly what a reviewer notices first.

The trigger is the take-home assignment itself; the submission deadline is not yet known (§8).

The committed approach makes three watcher-trust guarantees the spine of the system: (1) one press starts a background game at a watchable pace that, on a healthy system, reaches its result within seconds; (2) a reload or reconnect shows every **confirmed move** so far and then continues live; (3) an unrecoverable failure ends the **session** as errored and says so live — a move is never made up on a player's behalf. The engine is the single authority on the board and the outcome; the session mirrors only what the engine confirmed, and a retried move that already landed is recognised as already applied, so a timeout can neither double a mark nor fail a healthy game.

Traceability:
- Competitive pass (2026-12-22): of the bot-vs-bot viewers and demos checked (a snake-bot arena's board viewer, a chess server's game stream, an engine-championship broadcast, a browser tic-tac-toe demo, an AI match platform), none documents all three watcher guarantees together; the snake-bot arena substitutes a move for a timed-out bot, which this spec deliberately rejects (guarantee 3).
- Failure-mode pass: the sharpest vector was "reject duplicates" fighting "safe to retry" — a move that landed but whose confirmation was lost must be recognised as already applied, not as a conflict (AC-13/AC-14). Further vectors — unbounded session growth, retry storms, the engine being reachable around the session, an engine restart reported as "not found" — are answered in AC-03, AC-09, AC-17, §6 and §6.1.
- The assignment requires: board management, move validation and outcome in the engine; session creation, simulation and session details with move history in the session service; a page with a Start Simulation control, a live 3×3 board, status, move log and error messages; and an integration test of a full automated game.

## 2. Goals

- A hiring reviewer sees a complete automated game unfold move by move from a single press, and can judge the whole submission in one sitting.
- Every piece of game state has exactly one owner: the page and the session never show a move the engine has not confirmed, even across timeouts, retries and concurrent sessions.
- Failures are surfaced honestly and promptly — named, live, and never hidden behind a stuck board or a substituted move.

## 3. Non-goals

- **Human play or manual moves** — the assignment is a fully automated game; the page is watch-only.
- **Durable storage and recovery across restarts** — in-memory state is explicitly allowed; a persistence/recovery strategy is described in the README, not built.
- **Service discovery and an API gateway** — two services with fixed configuration gain little from them; the README explains when they would be added.
- **Accounts and authentication** — no personal data is involved; unguessable session identifiers are enough for a local demo.
- **Mid-game cancel, pause or step-by-step control** — it breaks the "simulate until the game concludes" contract; a new Start simply creates a new, independent session.
- **A separate front-end application with its own build toolchain** — a backend role is graded on the backend; the UI is one static page.

## 4. User stories

### US-01: Start an automated game

**As a** demo viewer
**I want** to choose a strategy for each player and press Start
**So that** a new session plays a whole game on its own, without any input from me

### US-02: Watch the game unfold live

**As a** demo viewer
**I want** each confirmed move to appear on the board one at a time at a watchable pace, with a move log and the current status
**So that** I can follow the game to its win or draw

### US-03: Catch up after reconnecting

**As a** demo viewer
**I want** a reload or dropped connection to show me every confirmed move so far and then keep updating
**So that** my board never disagrees with the real game

### US-04: See failures honestly

**As a** demo viewer
**I want** a plain-language error when the game cannot continue
**So that** I never watch a stuck board or a move made up on a player's behalf

### US-05: Trust the engine's rulings

**As a** hiring reviewer
**I want** the engine to be the only judge of whether a move is legal and how the game ended, with the session mirroring only what the engine confirmed
**So that** I can verify that each piece of state has one owner

### US-06: Survive timeouts without corruption

**As a** hiring reviewer
**I want** a move retried after a timeout to land at most once and never to fail a healthy game
**So that** I can trust the system over an unreliable network

### US-07: Inspect session and game state

**As a** hiring reviewer
**I want** to fetch a session's details (strategies, simulation state, move history) and the engine's own view of its game
**So that** I can check that both services agree without using the page

### US-08: Run and verify in one sitting

**As a** hiring reviewer
**I want** one command to start the whole system and one command to run every test, including a full automated game across both services, with no extra infrastructure
**So that** I can judge the work in a single sitting

### US-09: Keep games watch-only

**As a** hiring reviewer
**I want** no one but a session's automated players to be able to change its game through the game page or the session, and sessions to be impossible to discover without their identifier
**So that** "played automatically by the services" actually holds

## 5. Acceptance criteria

### AC-01 (US-01) — happy path

**Given** a demo viewer on the game page has chosen the rule-based strategy for X and the random strategy for O
**When** the demo viewer presses Start
**Then** the system creates a new session with those strategies and starts its simulation straight away (creating a session and starting its simulation are two distinct steps; Start performs both), the page starts following that session without waiting for the game to finish, and, at the default pace, the first confirmed move appears within 2 seconds

### AC-02 (US-01) — error

**Given** a demo viewer asks to start a session with a strategy that is not one of the offered strategies
**When** the demo viewer presses Start
**Then** the system creates no session and tells the demo viewer which strategies are available

### AC-03 (US-01) — domain invariant: running-session limit

**Given** the number of running sessions has reached the running-session limit
**When** a demo viewer presses Start
**Then** the system creates no session and tells the demo viewer that too many games are running and to try again shortly

### AC-04 (US-01) — domain invariant: sessions are independent

**Given** session A is still running for a demo viewer
**When** the demo viewer presses Start again
**Then** an independent session B starts and the page follows it, session A plays its game to the end on its own, and no move of one session ever appears in the other

### AC-05 (US-02) — happy path

**Given** a demo viewer is following a running session
**When** the automated players play the game out
**Then** each confirmed move appears on the board and in the move log in order (move number, player, cell), the status reads "in progress" until the end, and the game ends with either a win (naming the winner and the winning line) or a draw, within 15 seconds of pressing Start at the default pace

### AC-06 (US-03) — happy path

**Given** a session has confirmed moves 1 to N and a demo viewer reloads the page or reconnects
**When** the page reconnects to that session
**Then** the board and the move log show confirmed moves 1 to N in order with no gaps or duplicates and then continue live; if the session has already finished, the demo viewer sees the final board and result and no further updates arrive; if the session has errored, the demo viewer sees the last confirmed board and the same plain-language error reason, and no further updates arrive. A reload keeps following the same session, and the session's page link opens the same session in another tab

### AC-07 (US-04) — error

**Given** a session is running and the engine stays unreachable beyond the per-move retry budget (§6 Retry tolerance)
**When** the session cannot get its next move confirmed
**Then** the session ends as errored, the demo viewer sees a plain-language reason live, the board stays at the last confirmed move, and no move is made up on a player's behalf

### AC-07b (US-04) — error: the engine refuses a move

**Given** a session is running
**When** the engine refuses the session's move under a game rule or a move-number rule
**Then** the session ends as errored at once (no retry), the demo viewer sees the broken rule named in plain language live, the board stays at the last confirmed move, and the strategy is never asked for a different move under the same move number; a failure of the engine itself (no connection, no answer in time, an internal engine failure) is not a refusal and is retried within the retry budget (AC-07, AC-08)

### AC-07c (US-04) — error: engine unavailable at Start

**Given** the engine is unreachable
**When** a demo viewer presses Start
**Then** the session is still created and its simulation started straight away and the page follows it; once the retry budget is spent the session ends as errored and the demo viewer is told live "the game engine is unavailable", with no move shown

### AC-08 (US-04) — error: transient outage

**Given** a session is running and the engine is briefly unreachable for less than the retry budget
**When** the engine becomes reachable again
**Then** the game continues to its result, the demo viewer sees no error, and no move is missing or doubled

### AC-09 (US-04) — cross-context

**Given** a session is running and the engine no longer knows that session's game (for example, it restarted and lost its in-memory state)
**When** the session submits its next move
**Then** the session ends as errored and the demo viewer is told "the game engine lost this game" — not a generic "not found"

### AC-10 (US-05) — error

**Given** a game is in progress
**When** a move is submitted to an occupied cell, to a cell outside the board, or by the player whose turn it is not
**Then** the engine refuses the move, names the rule it broke in plain language, and the board is unchanged

### AC-11 (US-05) — domain invariant: no moves after the game is over

**Given** a game has already been won or drawn
**When** a further move is submitted for that game
**Then** the engine refuses it, explaining that the game is already over, and the board and outcome are unchanged; an identical retry of a move that was already applied — including the move that ended the game — is not a further move and receives its original confirmation (AC-13), so only move numbers above the last confirmed one are refused as "game over"

### AC-12 (US-05) — cross-context

**Given** a session is playing its game through the engine
**When** a move is proposed by an automated player's strategy
**Then** the session records and shows the move only after the engine confirms it, the game status shown (in progress / won / draw) always equals the engine's game status, the session's simulation state (created / running / finished / errored) is shown separately and for an errored session may legitimately differ from the game status, and once the engine declares a win or draw the session finishes and makes no further moves

### AC-13 (US-06) — domain invariant: a move number is applied at most once

**Given** a game whose last confirmed move is N, and move K (K ≤ N) was applied by the engine but its confirmation was lost to a timeout
**When** the session sends move K again with the same cell
**Then** the engine applies it only once, the retry receives the original confirmation — the board and game status as they were right after move K — and the session records move K exactly once

### AC-14 (US-06) — domain invariant: moves are accepted once and in order

**Given** a game whose last confirmed move is N
**When** a move numbered N or lower arrives with a different cell from the one applied under that number, or a move numbered higher than N+1 arrives
**Then** the engine refuses it, naming the rule "each move number is accepted once and in order", and the board is unchanged; the player of a move is fixed by its move number (odd numbers are X, even are O), so a move naming the other player is refused as out of turn (AC-10)

### AC-14b (US-06) — domain invariant: concurrent submissions

**Given** a game whose last confirmed move is N
**When** two submissions of move N+1 arrive at the same time
**Then** exactly one of them takes effect and the board holds exactly one mark for move N+1; if the two submissions are identical, the other receives the same confirmation, and if they differ, the other is refused under "each move number is accepted once and in order"

### AC-15 (US-07) — happy path

**Given** a session exists
**When** a hiring reviewer asks for that session's details and, separately, for the engine's view of its game
**Then** the reviewer sees the session's strategies, simulation state, the identifier of its game in the engine, board, game status and full move history in order, and the engine's view shows the same board and game status (for an errored session the engine may be at most one unconfirmed move ahead — §6 Integrity)

### AC-16 (US-09) — authorization

**Given** a hiring reviewer or demo viewer does not know a session's identifier
**When** they address a session in any way — asking for its details, following it live, or starting its simulation — using an unknown or mistyped identifier
**Then** the response for an unknown, made-up, or retention-expired identifier is identical, reveals neither whether such a session ever existed nor any other session's data, and the system offers no way to list sessions

### AC-17 (US-09) — authorization

**Given** a session is running
**When** anyone other than that session's automated players tries, through the game page or the session, to place a move in that session
**Then** the system refuses, the board and move log are unchanged, and the game page offers no control for placing a move

### AC-18 (US-07) — domain invariant: a session plays its game once

**Given** a session whose simulation state is running, finished or errored (only a created session can be started)
**When** a simulation of that session is requested again
**Then** the system refuses, explaining that a session plays its game only once, and the existing game is untouched

### AC-19 (US-08) — happy path

**Given** a clean checkout of the repository and only the prerequisites listed in the README
**When** a hiring reviewer runs the single documented start command and, separately, the single documented test command
**Then** the game page opens and Start plays a game to its result, and every test passes — including a full automated game across both services — without a container runtime

## 6. Non-functional requirements

| Aspect | Target | Measurement |
|---|---|---|
| Game duration, healthy system | ≤ 15 s from Start to result (≤ 9 moves) at the default pace of ≈ 1 s per move; pace configurable 0.5–2 s by the operator in the session service's configuration (the demo viewer does not choose it); the pace applies between moves only — move 1 is played as soon as the simulation starts (timing targets in §5 and §7 apply at the default pace) | system test asserts elapsed time per game |
| Start responsiveness p95 (session created, not waiting for the game) | ≤ 300 ms | timing assertion in the session-service slice test |
| Live delay p95 (engine confirmation → shown to a following viewer) | ≤ 500 ms | timestamps logged at confirmation and delivery; checked in the system test |
| Concurrency | ≤ 100 sessions that are created or running (this is the running-session limit; the 101st Start is refused); 0 cross-session move mixing with 20 parallel sessions | slice test running 20 sessions in parallel + a limit test |
| Retry tolerance | retry budget = 5 s per move, reset after each confirmed move; spent by: no connection, no answer within the call timeout, an internal engine failure; engine outage ≤ 5 s per move → game continues; longer → session errored ≤ 10 s after the first failed attempt; a rule refusal by the engine is never retried (AC-07b); the backoff curve is left to design | slice tests against a stubbed engine with injected delay/outage |
| Integrity | 0 duplicate marks; 0 divergence between the session's move log and the engine's board for created, running and finished sessions, incl. retry-after-timeout and concurrent submissions; an errored session may trail the engine by at most one unconfirmed move | assertions in slice and system tests |
| Retention of finished sessions | finished/errored sessions and their engine games viewable ≥ 15 min after finishing and removed ≤ 30 min after finishing; an engine game is kept at least as long as its session; a created session whose simulation is never started is removed after 15 min | slice tests with a controlled clock in both services |
| Durability | none — a restart loses all sessions and games (accepted: in-memory state) | documented in the README |
| Reviewer setup | 1 start command, 1 test command; full test suite ≤ 3 min on a developer laptop; no container runtime required | CI job duration + README |

## 6.1 Security / privacy

- **Data classification:** public — game boards and strategy names; nothing confidential is processed.
- **Personal data touched:** none.
- **AuthZ/AuthN impact:** no authentication (local demo). Checks that run: only a session's own automated players make moves in its game; a session is reachable only by its unguessable identifier; there is no way to list sessions; only strategies from the offered list are accepted.
- **Abuse cases:**
  - Start spam: running-session limit of 100; beyond it Start is refused with a plain message (AC-03).
  - Session enumeration: identifiers are random and unguessable; an unknown identifier is indistinguishable from a non-existent one (AC-16).
  - Moving around the session, directly at the engine: the engine is not exposed beyond the deployment boundary in the containerised run; in the local run the engine is directly reachable — such a move is refused by the move-number rules or ends the session as errored (never a silently corrupted board); this is an accepted limitation documented in the README, and AC-17 is guaranteed through the game page and the session only.
  - Junk in the strategy field: anything outside the offered list is refused before a session is created (AC-02).
  - Retry storm while the engine is degraded: retries are bounded with backoff and capped by the running-session limit (§6 Retry tolerance, Concurrency).
- **Security review:** N/A — no personal data, no authentication boundary, local demo; revisit if the system is ever exposed publicly.

## 7. Metrics / KPIs

- **First-run success** — baseline: 0 runs; target: one person other than the author goes from a clean checkout to a finished game on the page using only the README in ≤ 10 min, before submission.
- **Full-game test stability** — baseline: the test does not exist yet; target: the full automated game test across both services passes 20 of 20 consecutive CI runs, before submission.
- **Failure-scenario coverage** — baseline: 0%; target: 100% of the error and invariant ACs (AC-02, 03, 04, 06, 07, 07b, 07c, 08, 09, 10, 11, 13, 14, 14b, 16, 17, 18) have an automated test, before submission.
- **Demo pacing** — baseline: n/a (new); target: median game duration across system-test runs at the default pace between 5 and 15 s, before submission.

## 8. Open questions

- [ ] What is the submission deadline, and so how much time is there for polish? Default now: about one week. — owner: candidate (take-home author), due: before `sdd:tasks`
- [ ] What exact pace between moves, and what exact priority order for the rule-based strategy? Default now: 1 s per move; win → block → take centre → take a corner → any empty cell. — owner: candidate (take-home author), due: before `sdd:design`
- [ ] The repo conventions (CLAUDE.md, architecture-map) say a duplicate move number is rejected as a conflict, while AC-13 requires a retried identical move to be recognised as already applied. How should the conventions be updated? Default now: as AC-11/AC-13/AC-14/AC-14b now state — an identical retry of any applied move gets its original confirmation and is checked before the "game over" rule; a different cell under an applied number = conflict. — owner: candidate (take-home author), due: before `sdd:design` (record as an ADR)
