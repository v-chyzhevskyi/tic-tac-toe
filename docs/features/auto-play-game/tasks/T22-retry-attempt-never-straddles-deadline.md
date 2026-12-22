# T22 — Never let a retry attempt straddle the 5 s deadline, so the final attempt always starts at it

> Follow-up from `_review/review-2026-12-22.md` (review F-01).

- **Layer:** domain
- **Depends on:** T06, T11, T19
- **Acceptance criteria:** AC-07, AC-08 — see `spec.md` §5 and the review record for the finding text.

## Definition of done

RetryBudget knows the longest one attempt can take (connect + read timeout); when the next attempt could not finish before the deadline it waits until exactly the deadline instead. A unit test with attempts that each time out pins it, and slice tests with a hanging (delayed-response) engine show a ~4.5 s outage is absorbed and a ~7 s one errors within 10 s.

## Files

- `session-service/src/main/java/com/tictactoe/session/domain/RetryBudget.java`
- `session-service/src/main/java/com/tictactoe/session/config/SessionConfig.java`
- `session-service/src/test/java/com/tictactoe/session/domain/RetryBudgetTest.java`
- `session-service/src/test/java/com/tictactoe/session/slice/StubEngine.java`
- `session-service/src/test/java/com/tictactoe/session/slice/EngineFailureSliceTest.java`
