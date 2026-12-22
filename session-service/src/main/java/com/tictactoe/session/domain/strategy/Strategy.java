package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Player;

/**
 * How an automated player picks its next cell from the last confirmed board. It only chooses: every
 * ruling comes from the engine.
 */
public interface Strategy {

  /** An empty cell for {@code me}. Never asked on a full board. */
  Cell choose(Board board, Player me);

  static void requireEmptyCell(Board board) {
    if (board.emptyCells().isEmpty()) {
      throw new IllegalStateException("no empty cell: the engine has already ruled");
    }
  }
}
