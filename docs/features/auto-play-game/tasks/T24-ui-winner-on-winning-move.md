# T24 — Name the winner on the winning move in the live view

> Follow-up from `_review/review-2026-12-22.md` (review F-03).

- **Layer:** ui
- **Depends on:** T17
- **Acceptance criteria:** AC-05, AC-06 — see `spec.md` §5 and the review record for the finding text.

## Definition of done

A move with gameStatus WON shows 'Game: <player> won' (never 'undefined won') before the finished event arrives; a page test asserts the Game line after the last move and before finished.

## Files

- `session-service/src/main/resources/static/index.html`
- `session-service/src/test/java/com/tictactoe/session/page/LiveViewPageTest.java`
