package com.tictactoe.engine.domain;

/** The target cell is outside the board. */
public final class CellOffBoardException extends GameRuleViolation {

  public CellOffBoardException() {
    super("That cell is outside the 3×3 board.");
  }
}
