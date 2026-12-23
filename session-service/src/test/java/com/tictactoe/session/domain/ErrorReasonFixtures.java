package com.tictactoe.session.domain;

/** One errored reason per provider or model-strategy kind. */
public final class ErrorReasonFixtures {

  private ErrorReasonFixtures() {}

  public static ErrorReason keyRefused() {
    return ErrorReason.providerKeyRefused();
  }

  public static ErrorReason creditExhausted() {
    return ErrorReason.providerCreditExhausted();
  }

  public static ErrorReason modelUnavailable() {
    return ErrorReason.providerModelUnavailable();
  }

  public static ErrorReason providerFailed() {
    return ErrorReason.providerFailed();
  }

  public static ErrorReason strategyFailed() {
    return ErrorReason.strategyFailed();
  }
}
