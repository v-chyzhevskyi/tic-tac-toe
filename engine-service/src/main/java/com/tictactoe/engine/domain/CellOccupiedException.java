package com.tictactoe.engine.domain;

/** The target cell already holds a mark. */
public final class CellOccupiedException extends GameRuleViolation {

  public CellOccupiedException() {
    super("That cell is already taken.");
  }
}
