package com.tictactoe.session.domain;

/** A language model was named for a player whose strategy is not the model strategy (AC-03). */
public final class LanguageModelNotAllowedException extends RuntimeException {

  public LanguageModelNotAllowedException() {
    super("A language model can be chosen only with the model strategy.", null, false, false);
  }
}
