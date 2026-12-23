package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.Player;
import java.util.List;
import java.util.Random;

/** A uniformly random empty cell. */
public final class RandomStrategy implements Strategy {

  private final Random random;

  public RandomStrategy(Random random) {
    this.random = random;
  }

  @Override
  public ProposedMove choose(Board board, Player me) {
    return new ProposedMove(pick(board), MoveOrigin.strategy());
  }

  /** A uniformly random empty cell. */
  public Cell pick(Board board) {
    Strategy.requireEmptyCell(board);
    List<Cell> empty = board.emptyCells();
    return empty.get(random.nextInt(empty.size()));
  }
}
