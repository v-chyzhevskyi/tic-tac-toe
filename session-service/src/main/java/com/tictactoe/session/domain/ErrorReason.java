package com.tictactoe.session.domain;

import java.util.Objects;

/** Why a session errored. Plain language, repeated unchanged on reconnect. */
public record ErrorReason(Kind kind, String message, String rule) {

  public enum Kind {
    ENGINE_UNAVAILABLE,
    GAME_LOST,
    RULE_REFUSED,
    PROVIDER_KEY_REFUSED,
    PROVIDER_CREDIT_EXHAUSTED,
    PROVIDER_MODEL_UNAVAILABLE,
    PROVIDER_FAILED,
    STRATEGY_FAILED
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

  /** The model provider refused the key (AC-09). */
  public static ErrorReason providerKeyRefused() {
    return new ErrorReason(Kind.PROVIDER_KEY_REFUSED, "The model provider refused the key.", null);
  }

  /** The model provider credit is exhausted (AC-09). */
  public static ErrorReason providerCreditExhausted() {
    return new ErrorReason(
        Kind.PROVIDER_CREDIT_EXHAUSTED, "The model provider credit is exhausted.", null);
  }

  /** The chosen language model is not available to this key (AC-09). */
  public static ErrorReason providerModelUnavailable() {
    return new ErrorReason(
        Kind.PROVIDER_MODEL_UNAVAILABLE,
        "The chosen language model is not available to this key.",
        null);
  }

  /** Any other provider failure (AC-10b). */
  public static ErrorReason providerFailed() {
    return new ErrorReason(Kind.PROVIDER_FAILED, "The model provider failed unexpectedly.", null);
  }

  /** An unexpected fault in the model strategy's own code (AC-10, AC-10b). */
  public static ErrorReason strategyFailed() {
    return new ErrorReason(Kind.STRATEGY_FAILED, "The model strategy failed.", null);
  }
}
