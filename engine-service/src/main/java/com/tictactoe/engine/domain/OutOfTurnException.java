package com.tictactoe.engine.domain;

/** The move names the player whose turn it is not. */
public final class OutOfTurnException extends GameRuleViolation {

  public OutOfTurnException() {
    super("It is not this player's turn: odd move numbers are X, even are O.");
  }
}
