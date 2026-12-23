package com.tictactoe.session.domain;

/** The model-session limit is reached; no session was created (AC-14). */
public final class ModelSessionLimitReachedException extends RuntimeException {

  public ModelSessionLimitReachedException() {
    super(
        "Too many games with a language model are running. Try again shortly.", null, false, false);
  }
}
