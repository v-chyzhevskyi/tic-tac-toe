# T23 — Pin that an expired session id gets the same 404 as an unknown one

> Follow-up from `_review/review-2026-12-22.md` (review F-02).

- **Layer:** tests
- **Depends on:** T15
- **Acceptance criteria:** AC-16 — see `spec.md` §5 and the review record for the finding text.

## Definition of done

After a sweep removes a session, reading, starting and streaming it raise the same SessionNotFoundException / byte-identical 404 as a random id, asserted by a test.

## Files

- `session-service/src/test/java/com/tictactoe/session/app/ExpireSessionsTest.java`
