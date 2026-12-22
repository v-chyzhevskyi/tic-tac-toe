package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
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
  public Cell choose(Board board, Player me) {
    Strategy.requireEmptyCell(board);
    List<Cell> empty = board.emptyCells();
    return empty.get(random.nextInt(empty.size()));
  }
}
