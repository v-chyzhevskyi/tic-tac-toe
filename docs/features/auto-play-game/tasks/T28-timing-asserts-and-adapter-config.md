# T28 — Remove single-sample timing asserts and the adapter's dependency on config

> Follow-up from `_review/review-2026-12-22.md` (review F-07, F-08).

- **Layer:** tests
- **Depends on:** T13, T14
- **Acceptance criteria:** n/a (quality / convention) — see `spec.md` §5 and the review record for the finding text.

## Definition of done

SessionControllerTest drops its one-shot 300 ms assert (p95 test stays); EngineClientTest's timeout bound is ~2x the read timeout; SessionStreamController takes its heartbeat Duration from SessionConfig and imports nothing from config/.

## Files

- `session-service/src/test/java/com/tictactoe/session/adapters/in/web/SessionControllerTest.java`
- `session-service/src/test/java/com/tictactoe/session/adapters/out/engine/EngineClientTest.java`
- `session-service/src/main/java/com/tictactoe/session/adapters/in/web/SessionStreamController.java`
- `session-service/src/main/java/com/tictactoe/session/config/SessionConfig.java`
