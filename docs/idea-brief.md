---
status: Draft
owner: "candidate (take-home author)"
updated_at: "2026-12-23"
depth: "medium"
---

# Idea brief — sdd-tic-tac-toe

## 1. Raw idea

The owner gave the take-home assignment document as the idea. Its overview, word for word: "In this assignment, you will build a distributed Tic Tac Toe application in which the game is played automatically by the microservices. The system is composed of three main components: Game Engine Service: Manages the core game logic, including board management, move validation, and determining game outcomes. Game Session Service: Oversees game sessions and automates moves for both players by coordinating with the Game Engine Service. User Interface (UI): Provides a visual presentation of the game board and displays the progress of the automated game as the microservices play against each other."

**Follow-up idea (2026-12-23), on top of the shipped auto-play game, in the owner's words:** "на основі поточного рішення хочу додати два нових моди аі модель грає з іншою моделлю, так рандомайзер грає проти моделі тобто перед вибором наступного кроку потрібно робити запит в модель і питати який зробити крок." (Translation: based on the current solution, add two new modes: an AI model plays another model, and the randomizer plays against a model; before choosing the next move, the model is asked which move to make.)

## 2. Problem

This is a hiring take-home for a Backend Engineer role. A reviewer scores the submission, and the owner wants it judged on senior engineering judgement, not on how many features it has. The spec contains a tension that a literal build gets wrong: "simulate until the game concludes" in one call finishes almost instantly, so the "real-time" board has nothing live to show.

The model-player follow-up exists to show that same judgement under a harder dependency. A hosted language model is slow (1–10 seconds per answer), costs money, needs a key the reviewer may not have, and can answer with an occupied cell, free text or nothing at all. The owner's goal is for the reviewer to see that this dependency is isolated and contained, not to impress with "AI plays tic-tac-toe".

## 3. Users

- **Hiring reviewer** (backend engineers on the hiring team): reads the code, README and tests, and runs the system once, usually in a single sitting. They're the main audience, and every moving part is one more thing they have to get running. They may have no model-provider key at all, so the base demo must work without one.
- **Demo viewer** (the same reviewer, at the UI): presses "Start Simulation" and watches two automated players finish a game move by move. With a key set, they can also choose a model player for X and/or O and see where each move came from.
- **The owner** (running it locally with their own key): uses the model modes to rehearse the demo. The owner's local models were checked and ruled out: one is an embedding model that cannot generate moves, one is a reranker, and one is a small model tuned for rewriting search queries.

## 4. Why now

The trigger is the take-home assignment itself. The interview didn't establish a deadline (see §8). The model-player follow-up comes after the core auto-play game shipped: the pluggable move strategy now exists, so this is the moment to show it carrying a real, unreliable implementation.

## 5. Out of scope

- **Service discovery:** for two services it reads as box-ticking. It goes in the README discussion as "when I'd add it".
- **API gateway:** a third service for little gain, since the page is served by the session service itself and doesn't need cross-origin access. Discussed in the README.
- **Durable storage and recovery:** in-memory is explicitly allowed. A persistence and recovery strategy is described in the README, not built.
- **A separate front-end app with its own build toolchain:** a backend role is graded on the backend, so the UI is one static page.
- **Chaos / fault-injection toggle:** it could make the demo look broken. Kept as a README idea.
- **A step-by-step, UI-driven move control:** it breaks the spec's "simulate until it concludes" contract. Mentioned as a rejected alternative.
- **Running a model locally or bundling one with the system:** a multi-gigabyte download and slow inference would add the exact moving part §6 warns about, and the owner's local models can't play. The model comes from one hosted provider, Together AI.
- **Free-text model names:** the page offers only the configured list, so a typo or an unavailable model is not a new failure mode and cost stays bounded.
- **A key shipped in the repository or handed to the reviewer:** each person sets their own key; without one, model players are disabled.
- **The model explaining its moves:** more about prompts than backend, and model text would have to be escaped on the page. Not built.
- **Model-vs-model tournaments or win statistics:** a different product (benchmarking), not a demo.

## 6. Risks

- **The background simulation loop (weakest spot):** assumes a game runs cleanly from start to finish. Fails if the viewer reconnects halfway, the service restarts mid-game, or a game has to be cancelled. Lifetime and cleanup of running games need explicit handling and the heaviest testing.
- **The model as a move source (weakest spot of the follow-up):** assumes the model answers in time with a legal cell. False when it returns an occupied cell, free text, an error or nothing. Mitigation: the session checks the answer before sending it to the engine, re-asks a few times and tells the model what was wrong, and falls back to a random move once the per-move time budget runs out. The game always finishes, and the fallback is marked on the page.
- **Pace vs model latency:** assumes model calls are fast. They take 1–10 seconds and longer with re-asks, so a model-vs-model game could drag. Mitigation: the existing pause between moves becomes a minimum, model thinking time counts towards it, and a hard per-move budget caps the total.
- **The reviewer has no key:** assumes a key is present. Without one, the model options must be visibly disabled, not broken, and the tests must exercise every model failure against a stubbed provider so the handling is reviewable without a key.
- **Retry after a timeout:** assumes a timed-out move didn't land. If it did, a blind retry puts two moves on the board. Mitigation: every move carries a sequence number, and the engine rejects duplicates and out-of-order moves.
- **Two services holding game data:** assumes they agree. If the session's move log and the engine's board drift apart, the "one owner per piece of state" claim breaks. Mitigation: the engine is the only authority on board and status, and the session records only what the engine confirms. A model's chosen cell is a proposal until the engine confirms it.
- **Over-engineering read:** assumes extras impress. A reviewer may instead penalise unnecessary moving parts, which is why §5 is long and why model players are opt-in.
- **End-to-end test flakiness:** a test that runs both services is slow and fragile if it's the only kind. Hence layered tests. No test may call the real model provider.

## 7. Recommendation

Do the core requirements very well and argue the tradeoffs in writing. Starting a simulation returns immediately. A background loop plays moves at a watchable pace and pushes each move to a single static page over a one-way server push. The engine owns the board and status. Moves are idempotent and sequenced, and the session retries with backoff, then marks the game as errored and tells the page live. Move generation sits behind a pluggable strategy, with random and rule-based players chosen per player when a session is created. Tests come in layers: engine rule tests, session tests against a stubbed engine for failure cases, and one full two-service game.

Follow-up: add a "model" strategy alongside random and rule-based, chosen per player, so model-vs-model and random-vs-model are combinations rather than new modes. For a model player the viewer also picks a model from a configured list with a default. The model is asked for each move through Together AI. A bad answer is re-asked with feedback within a per-move time budget, then replaced by a random fallback. Every move event says where the move came from (model or fallback), how many attempts it took and how long. Without a key the option is disabled and nothing else changes.

## 8. Open questions

- What is the submission deadline, and so how much time is there for polish? Owner: candidate.
- What pace between moves keeps the demo watchable without dragging? Owner: candidate, during design.
- What happens to a running game when the viewer disconnects or presses start again: cancel, resume or ignore? Owner: candidate, during specify.
- How should the system be run for the reviewer: one command for both services and the page, or separate run instructions? Owner: candidate, during survey.
- Which models go in the configured list, and which is the default? Owner: candidate, during specify.
- How many re-asks, and how long is the per-move time budget? Owner: candidate, during specify.
- How does the model see the board, and in what form must it answer, so that its reply can be checked? Owner: candidate, during design.
- Does a provider-side failure (bad key, quota exhausted, provider down) also fall back to random, or does it end the game as errored? Owner: candidate, during specify.
