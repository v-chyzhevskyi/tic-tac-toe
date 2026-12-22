---
status: Draft
owner: "candidate (take-home author)"
updated_at: "2026-12-22"
depth: "medium"
---

# Idea brief — sdd-tic-tac-toe

## 1. Raw idea

The owner gave the take-home assignment document as the idea. Its overview, word for word: "In this assignment, you will build a distributed Tic Tac Toe application in which the game is played automatically by the microservices. The system is composed of three main components: Game Engine Service: Manages the core game logic, including board management, move validation, and determining game outcomes. Game Session Service: Oversees game sessions and automates moves for both players by coordinating with the Game Engine Service. User Interface (UI): Provides a visual presentation of the game board and displays the progress of the automated game as the microservices play against each other."

## 2. Problem

This is a hiring take-home for a Backend Engineer role. A reviewer scores the submission, and the owner wants it judged on senior engineering judgement, not on how many features it has. The spec contains a tension that a literal build gets wrong: "simulate until the game concludes" in one call finishes almost instantly, so the "real-time" board has nothing live to show.

## 3. Users

- **Hiring reviewer** (backend engineers on the hiring team): reads the code, README and tests, and runs the system once, usually in a single sitting. They're the main audience, and every moving part is one more thing they have to get running.
- **Demo viewer** (the same reviewer, at the UI): presses "Start Simulation" and watches two automated players finish a game move by move.

## 4. Why now

The trigger is the take-home assignment itself. The interview didn't establish a deadline (see §8).

## 5. Out of scope

- **Service discovery:** for two services it reads as box-ticking. It goes in the README discussion as "when I'd add it".
- **API gateway:** a third service for little gain, since the page is served by the session service itself and doesn't need cross-origin access. Discussed in the README.
- **Durable storage and recovery:** in-memory is explicitly allowed. A persistence and recovery strategy is described in the README, not built.
- **A separate front-end app with its own build toolchain:** a backend role is graded on the backend, so the UI is one static page.
- **Chaos / fault-injection toggle:** it could make the demo look broken. Kept as a README idea.
- **A step-by-step, UI-driven move control:** it breaks the spec's "simulate until it concludes" contract. Mentioned as a rejected alternative.

## 6. Risks

- **The background simulation loop (weakest spot):** assumes a game runs cleanly from start to finish. Fails if the viewer reconnects halfway, the service restarts mid-game, or a game has to be cancelled. Lifetime and cleanup of running games need explicit handling and the heaviest testing.
- **Retry after a timeout:** assumes a timed-out move didn't land. If it did, a blind retry puts two moves on the board. Mitigation: every move carries a sequence number, and the engine rejects duplicates and out-of-order moves.
- **Two services holding game data:** assumes they agree. If the session's move log and the engine's board drift apart, the "one owner per piece of state" claim breaks. Mitigation: the engine is the only authority on board and status, and the session records only what the engine confirms.
- **Over-engineering read:** assumes extras impress. A reviewer may instead penalise unnecessary moving parts, which is why §5 is long.
- **End-to-end test flakiness:** a test that runs both services is slow and fragile if it's the only kind. Hence layered tests.

## 7. Recommendation

Do the core requirements very well and argue the tradeoffs in writing. Starting a simulation returns immediately. A background loop plays moves at a watchable pace and pushes each move to a single static page over a one-way server push. The engine owns the board and status. Moves are idempotent and sequenced, and the session retries with backoff, then marks the game as errored and tells the page live. Move generation sits behind a pluggable strategy, with random and rule-based players chosen per player when a session is created. Tests come in layers: engine rule tests, session tests against a stubbed engine for failure cases, and one full two-service game.

## 8. Open questions

- What is the submission deadline, and so how much time is there for polish? Owner: candidate.
- What pace between moves keeps the demo watchable without dragging? Owner: candidate, during design.
- What happens to a running game when the viewer disconnects or presses start again: cancel, resume or ignore? Owner: candidate, during specify.
- How should the system be run for the reviewer: one command for both services and the page, or separate run instructions? Owner: candidate, during survey.
