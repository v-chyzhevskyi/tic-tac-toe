# T26 — Classify engine answers to create-game and malformed requests consistently

> Follow-up from `_review/review-2026-12-22.md` (review F-05).

- **Layer:** infra
- **Depends on:** T07, T11
- **Acceptance criteria:** AC-07, AC-07b, AC-07c — see `spec.md` §5 and the review record for the finding text.

## Definition of done

createGame reads Problem bodies tolerantly like submitMove (an unreadable 4xx body is not retried as Unavailable); a create-time 4xx and a 400 on a move are classified as non-retryable without claiming the engine refused a move; events.md documents the mapping. Tests pin each outcome.

## Files

- `session-service/src/main/java/com/tictactoe/session/adapters/out/engine/EngineClient.java`
- `session-service/src/test/java/com/tictactoe/session/adapters/out/engine/EngineClientTest.java`
- `docs/features/auto-play-game/contracts/events.md`
