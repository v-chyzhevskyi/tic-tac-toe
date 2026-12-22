package com.tictactoe.session.domain;

import java.util.Objects;

/** Why a session errored. Plain language, repeated unchanged on reconnect. */
public record ErrorReason(Kind kind, String message, String rule) {

  public enum Kind {
    ENGINE_UNAVAILABLE,
    GAME_LOST,
    RULE_REFUSED
  }

  public ErrorReason {
    Objects.requireNonNull(kind);
    Objects.requireNonNull(message);
    if ((kind == Kind.RULE_REFUSED) != (rule != null)) {
      throw new IllegalArgumentException("rule is set iff the engine refused a move");
    }
  }

  /** The retry budget was spent (AC-07, AC-07c). */
  public static ErrorReason engineUnavailable() {
    return new ErrorReason(Kind.ENGINE_UNAVAILABLE, "The game engine is unavailable.", null);
  }

  /** The engine no longer knows the game (AC-09). */
  public static ErrorReason gameLost() {
    return new ErrorReason(Kind.GAME_LOST, "The game engine lost this game.", null);
  }

  /**
   * The engine refused a move under a rule (AC-07b): its Problem {@code type} and {@code detail}.
   */
  public static ErrorReason ruleRefused(String rule, String detail) {
    return new ErrorReason(Kind.RULE_REFUSED, detail, rule);
  }
}
