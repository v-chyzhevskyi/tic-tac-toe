package com.tictactoe.engine.domain;

/** A move numbered above the last one arrived after a win or draw. */
public final class GameAlreadyOverException extends GameRuleViolation {

  public GameAlreadyOverException() {
    super("The game is already over.");
  }
}
