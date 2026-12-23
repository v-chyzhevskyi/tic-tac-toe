package com.tictactoe.session.domain;

/**
 * Why a model player's move fell back to a random empty cell (AC-04): the cause that ended its
 * thinking budget.
 */
public enum FallbackReason {
  NO_USABLE_ANSWER("no usable answer"),
  NO_ANSWER_IN_TIME("no answer in time"),
  PROVIDER_TEMPORARILY_UNAVAILABLE("the model provider was temporarily unavailable");

  private final String wording;

  FallbackReason(String wording) {
    this.wording = wording;
  }

  /** The plain wording shown to the demo viewer. */
  public String wording() {
    return wording;
  }
}
