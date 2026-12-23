package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.ErrorReason;
import java.util.Objects;

/**
 * A strategy cannot choose and the session must end with {@link #reason()} (ADR-0002): a permanent
 * provider refusal, any other provider failure, or a fault in the strategy itself. Never an engine
 * reason.
 */
public final class StrategyFailure extends RuntimeException {

  private final ErrorReason reason;

  public StrategyFailure(ErrorReason reason) {
    super(Objects.requireNonNull(reason).message(), null, false, false);
    this.reason = reason;
  }

  public ErrorReason reason() {
    return reason;
  }
}
