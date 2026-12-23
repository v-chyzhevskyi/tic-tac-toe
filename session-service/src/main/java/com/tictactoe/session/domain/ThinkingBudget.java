package com.tictactoe.session.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * The thinking budget of one model move (ADR-0003): a deadline at asked-at plus the thinking time,
 * a number of attempts, and a per-attempt limit. Each failed attempt is counted with its cause; the
 * fallback reason is the cause of the last one, where an attempt cut at its limit or at the
 * deadline is "no answer in time" (AC-04). Not thread-safe: one budget belongs to one move.
 */
public final class ThinkingBudget {

  private final Clock clock;
  private final Instant askedAt;
  private final Instant deadline;
  private final int attempts;
  private final Duration thinkingTime;
  private final Duration attemptLimit;

  private int attemptsUsed;
  private FallbackReason lastCause;

  public ThinkingBudget(
      Clock clock, Instant askedAt, int attempts, Duration thinkingTime, Duration attemptLimit) {
    this.clock = Objects.requireNonNull(clock);
    this.askedAt = Objects.requireNonNull(askedAt);
    this.thinkingTime = Objects.requireNonNull(thinkingTime);
    this.attemptLimit = Objects.requireNonNull(attemptLimit);
    if (attempts < 1 || attempts > MoveOrigin.MAX_ATTEMPTS) {
      throw new IllegalArgumentException("attempts are 1.." + MoveOrigin.MAX_ATTEMPTS);
    }
    if (thinkingTime.isNegative()
        || thinkingTime.isZero()
        || thinkingTime.compareTo(MoveOrigin.MAX_THINKING_TIME) > 0) {
      throw new IllegalArgumentException("thinking time is above 0 and at most 10 s");
    }
    if (attemptLimit.isNegative() || attemptLimit.isZero()) {
      throw new IllegalArgumentException("the attempt limit is positive");
    }
    this.attempts = attempts;
    this.deadline = askedAt.plus(thinkingTime);
  }

  /** Whether another attempt may start: attempts and time are both left. */
  public boolean canAttempt() {
    return attemptsUsed < attempts && clock.instant().isBefore(deadline);
  }

  /** How long the next attempt may be awaited: the attempt limit, or the time left if shorter. */
  public Duration nextWait() {
    Duration left = Duration.between(clock.instant(), deadline);
    return left.compareTo(attemptLimit) < 0 ? left : attemptLimit;
  }

  /** The number of the attempt about to start (or that just produced a usable answer). */
  public int nextAttempt() {
    return attemptsUsed + 1;
  }

  /** The answer named no usable cell. */
  public void onUnusable() {
    fail(FallbackReason.NO_USABLE_ANSWER);
  }

  /** The provider was temporarily unavailable. */
  public void onTemporary() {
    fail(FallbackReason.PROVIDER_TEMPORARILY_UNAVAILABLE);
  }

  /** No answer came within the attempt limit or before the deadline; the call was cut. */
  public void onAttemptTimedOut() {
    fail(FallbackReason.NO_ANSWER_IN_TIME);
  }

  public int attemptsUsed() {
    return attemptsUsed;
  }

  /** Time since the move was asked, never above the thinking time (AC-07). */
  public Duration elapsed() {
    Duration elapsed = Duration.between(askedAt, clock.instant());
    if (elapsed.isNegative()) {
      return Duration.ZERO;
    }
    return elapsed.compareTo(thinkingTime) > 0 ? thinkingTime : elapsed;
  }

  /** The cause that ended the budget: the cause of the last failed attempt. */
  public FallbackReason fallbackReason() {
    if (lastCause == null) {
      throw new IllegalStateException("no attempt has failed");
    }
    return lastCause;
  }

  private void fail(FallbackReason cause) {
    if (attemptsUsed >= attempts) {
      throw new IllegalStateException("every attempt is already spent");
    }
    attemptsUsed++;
    lastCause = cause;
  }
}
