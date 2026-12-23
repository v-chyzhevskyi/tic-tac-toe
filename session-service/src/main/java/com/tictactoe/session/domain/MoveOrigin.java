package com.tictactoe.session.domain;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Where a confirmed move's cell came from (AC-04, ADR-0006): the strategy itself, the language
 * model's answer, or the model strategy's own fallback move. Attempts and thinking time are set iff
 * a language model was asked; the reason iff the move fell back.
 */
public record MoveOrigin(
    Kind kind, Integer attempts, Duration thinkingTime, FallbackReason fallbackReason) {

  /** The hard caps: the operator may lower them, never raise them (spec §6). */
  public static final int MAX_ATTEMPTS = 3;

  public static final Duration MAX_THINKING_TIME = Duration.ofSeconds(10);

  private static final MoveOrigin STRATEGY = new MoveOrigin(Kind.STRATEGY, null, null, null);

  public enum Kind {
    STRATEGY,
    MODEL,
    FALLBACK
  }

  public MoveOrigin {
    Objects.requireNonNull(kind);
    boolean asked = kind != Kind.STRATEGY;
    if ((attempts != null) != asked || (thinkingTime != null) != asked) {
      throw new IllegalArgumentException(
          "attempts and thinking time are set iff a model was asked");
    }
    if ((fallbackReason != null) != (kind == Kind.FALLBACK)) {
      throw new IllegalArgumentException("a fallback reason is set iff the move fell back");
    }
    if (asked) {
      if (attempts < 1 || attempts > MAX_ATTEMPTS) {
        throw new IllegalArgumentException("attempts are 1.." + MAX_ATTEMPTS);
      }
      thinkingTime = thinkingTime.truncatedTo(ChronoUnit.MILLIS);
      if (thinkingTime.isNegative() || thinkingTime.compareTo(MAX_THINKING_TIME) > 0) {
        throw new IllegalArgumentException("thinking time is 0.." + MAX_THINKING_TIME);
      }
    }
  }

  /** A random or rule-based move. */
  public static MoveOrigin strategy() {
    return STRATEGY;
  }

  /** The cell the language model named, on attempt {@code attempts}. */
  public static MoveOrigin model(int attempts, Duration thinkingTime) {
    return new MoveOrigin(Kind.MODEL, attempts, thinkingTime, null);
  }

  /** The model strategy's own random empty cell, after its thinking budget ran out. */
  public static MoveOrigin fallback(int attempts, Duration thinkingTime, FallbackReason reason) {
    return new MoveOrigin(Kind.FALLBACK, attempts, thinkingTime, Objects.requireNonNull(reason));
  }
}
