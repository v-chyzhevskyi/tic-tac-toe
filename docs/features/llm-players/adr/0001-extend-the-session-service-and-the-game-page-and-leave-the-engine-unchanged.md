---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
ticket: "llm-players"
---

# 0001 — Extend the session service and the game page, and leave the engine unchanged

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

The model strategy is a new way for an automated player to choose a cell, so it belongs where strategies live, in `session-service`. The demo viewer has to choose it and see its effects, which `ux-flows.md` adds as new states of SCR-01 (strategy and language model pickers, model strategy unavailable without a key) and SCR-02 (move origin per row, a thinking player). Downstream stages (`api`, `sequences`, `tasks`, `screens`, `plan-tests`, `review`) read the declared surfaces to decide what to produce.

## Decision drivers

- Spec §1: the point is that the strategy port really extends, and that the engine stays the only authority (US-08, AC-11).
- Page-level ACs: AC-01, AC-04, AC-13, AC-14, AC-17, AC-19 are observable only on the game page.
- Project ADR-0002: the services share no code. A change in the engine would be a second, unrelated contract change.
- Quality goal 4: the page is the first thing the hiring reviewer sees, so it needs its own tests.

## Considered options

1. **`[backend-service, web-frontend]`**: extend `session-service` and its game page. The engine is unchanged.
2. **`[backend-service]` only**: treat the page edits as a detail of `session-service`, with no `ui` tasks, no `screens` stage and no page tests of their own.

## Decision outcome

**Chosen:** option 1. Four acceptance criteria and the "thinking within 500 ms" target exist only on the page, so leaving the page out would leave them without tasks or tests. The engine needs nothing: a model's cell reaches it as an ordinary sequenced move.

## Consequences

**Positive**
- The `ui` task layer, the `screens` stage and the Playwright page tier cover the new states.
- The engine's contract, tests and deployment are untouched, so the session's copy of the engine DTOs cannot drift.

**Negative**
- More artifacts and tasks than a backend-only feature: the page has to be kept in step with the session API.

**Neutral**
- The page stays the static, client-rendered `index.html` of auto-play-game ADR-0002. Only its states grow.

## Links

- Spec: [[../spec.md]] §1, US-01, US-02, US-05, AC-11
- SAD: [[../sad.md]] §4, §5
- Related ADR: [[0006-carry-the-move-origin-on-every-confirmed-move-and-derive-the-thinking-state-on-the-page]], auto-play-game [[../../auto-play-game/adr/0002-render-the-game-page-client-side-from-sse-events]]
