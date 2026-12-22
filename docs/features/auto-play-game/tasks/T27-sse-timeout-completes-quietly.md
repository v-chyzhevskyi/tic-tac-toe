# T27 — Close an SSE stream quietly when its emitter times out

> Follow-up from `_review/review-2026-12-22.md` (review F-06).

- **Layer:** ports
- **Depends on:** T14
- **Acceptance criteria:** AC-06 — see `spec.md` §5 and the review record for the finding text.

## Definition of done

On emitter timeout the stream completes normally: no ERROR log, no problem+json written onto a started stream; a test with a short stream timeout asserts it.

## Files

- `session-service/src/main/java/com/tictactoe/session/adapters/in/web/SessionStreamController.java`
- `session-service/src/test/java/com/tictactoe/session/adapters/in/web/SessionStreamControllerTest.java`
