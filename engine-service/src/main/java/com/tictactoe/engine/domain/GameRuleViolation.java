package com.tictactoe.engine.domain;

/** A submitted move breaks a game rule. The message names the rule in plain language. */
public abstract sealed class GameRuleViolation extends RuntimeException
    permits CellOccupiedException,
        CellOffBoardException,
        OutOfTurnException,
        GameAlreadyOverException,
        SequenceConflictException {

  protected GameRuleViolation(String message) {
    super(message, null, false, false);
  }
}
