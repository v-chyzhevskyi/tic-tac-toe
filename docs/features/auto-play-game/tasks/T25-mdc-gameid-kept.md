# T25 — Keep gameId in the simulation thread's MDC after each engine call

> Follow-up from `_review/review-2026-12-22.md` (review F-04).

- **Layer:** infra
- **Depends on:** T07, T10
- **Acceptance criteria:** n/a (quality / convention) — see `spec.md` §5 and the review record for the finding text.

## Definition of done

EngineClient.submitMove leaves the caller's MDC gameId as it found it; a test asserts it.

## Files

- `session-service/src/main/java/com/tictactoe/session/adapters/out/engine/EngineClient.java`
- `session-service/src/test/java/com/tictactoe/session/adapters/out/engine/EngineClientTest.java`
