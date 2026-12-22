package com.tictactoe.session.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Random;

/**
 * The per-call retry budget (ADR-0005). The deadline is the start of the first failed attempt plus
 * the budget. Backoff starts at the initial step, doubles, is capped, and uses full jitter. A wait
 * that would pass the deadline is shortened so the final attempt starts exactly at it, and no
 * attempt starts after it. Not thread-safe: one budget belongs to one simulation.
 */
public final class RetryBudget {

  private final Clock clock;
  private final Random random;
  private final Duration budget;
  private final Duration initialBackoff;
  private final Duration maxBackoff;

  private Instant deadline;
  private Duration step;

  public RetryBudget(
      Clock clock, Random random, Duration budget, Duration initialBackoff, Duration maxBackoff) {
    this.clock = clock;
    this.random = random;
    this.budget = budget;
    this.initialBackoff = initialBackoff;
    this.maxBackoff = maxBackoff;
  }

  /**
   * Records that the attempt started at {@code attemptStartedAt} failed in a retryable way. Returns
   * how long to wait before the next attempt, or empty when the budget is spent.
   */
  public Optional<Duration> onFailure(Instant attemptStartedAt) {
    if (deadline == null) {
      deadline = attemptStartedAt.plus(budget);
      step = initialBackoff;
    } else {
      step = min(step.multipliedBy(2), maxBackoff);
    }
    Instant now = clock.instant();
    if (!attemptStartedAt.isBefore(deadline) || now.isAfter(deadline)) {
      return Optional.empty();
    }
    Duration jitter = Duration.ofMillis(random.nextLong(step.toMillis() + 1));
    return Optional.of(min(jitter, Duration.between(now, deadline)));
  }

  /** A call succeeded: the next failure starts a fresh budget. */
  public void reset() {
    deadline = null;
    step = null;
  }

  /** The current deadline, or null before the first failure. */
  public Instant deadline() {
    return deadline;
  }

  private static Duration min(Duration a, Duration b) {
    return a.compareTo(b) <= 0 ? a : b;
  }
}
