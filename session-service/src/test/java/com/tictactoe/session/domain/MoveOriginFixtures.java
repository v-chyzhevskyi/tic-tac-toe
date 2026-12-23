package com.tictactoe.session.domain;

import java.time.Duration;

/** Move origins for tests (data-model §Test fixtures). */
public final class MoveOriginFixtures {

  private MoveOriginFixtures() {}

  public static MoveOrigin strategy() {
    return MoveOrigin.strategy();
  }

  public static MoveOrigin model(int attempts, long thinkingMillis) {
    return MoveOrigin.model(attempts, Duration.ofMillis(thinkingMillis));
  }

  public static MoveOrigin fallback(int attempts, long thinkingMillis, FallbackReason reason) {
    return MoveOrigin.fallback(attempts, Duration.ofMillis(thinkingMillis), reason);
  }

  /** Every attempt used and the whole thinking time, with no answer in time. */
  public static MoveOrigin worstCase() {
    return fallback(3, 10_000, FallbackReason.NO_ANSWER_IN_TIME);
  }
}
