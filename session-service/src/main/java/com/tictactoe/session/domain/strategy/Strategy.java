package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Player;

/**
 * How an automated player picks its next cell from the last confirmed board. It only proposes:
 * every ruling comes from the engine (ADR-0002).
 */
public interface Strategy {

  /**
   * An empty cell for {@code me}, with where it came from. Never asked on a full board.
   *
   * @throws StrategyFailure when the session must end with the failure's reason
   * @throws InterruptedException when shutdown interrupts the wait: no move, no reason
   */
  ProposedMove choose(Board board, Player me) throws InterruptedException;

  static void requireEmptyCell(Board board) {
    if (board.emptyCells().isEmpty()) {
      throw new IllegalStateException("no empty cell: the engine has already ruled");
    }
  }
}
