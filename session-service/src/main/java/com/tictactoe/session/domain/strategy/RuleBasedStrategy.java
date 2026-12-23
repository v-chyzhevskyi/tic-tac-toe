package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.Player;
import java.util.List;
import java.util.Optional;

/**
 * Win → block → take the centre → take a corner → any empty cell. Ties go to the first cell in
 * row-major order, so two rule-based players replay the same game.
 */
public final class RuleBasedStrategy implements Strategy {

  private static final Cell CENTRE = new Cell(1, 1);
  private static final List<Cell> CORNERS =
      List.of(new Cell(0, 0), new Cell(0, 2), new Cell(2, 0), new Cell(2, 2));
  private static final int[][] LINES = {
    {0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}
  };

  @Override
  public ProposedMove choose(Board board, Player me) {
    Strategy.requireEmptyCell(board);
    Cell cell =
        completing(board, me)
            .or(() -> completing(board, me.opponent()))
            .or(() -> free(board, List.of(CENTRE)))
            .or(() -> free(board, CORNERS))
            .orElseGet(() -> board.emptyCells().getFirst());
    return new ProposedMove(cell, MoveOrigin.strategy());
  }

  /** The first empty cell that would give {@code player} three in a row. */
  private static Optional<Cell> completing(Board board, Player player) {
    return board.emptyCells().stream()
        .filter(cell -> makesLine(board.with(cell, player), cell, player.mark()))
        .findFirst();
  }

  private static boolean makesLine(Board board, Cell placed, Mark mark) {
    for (int[] line : LINES) {
      boolean throughPlaced =
          line[0] == placed.index() || line[1] == placed.index() || line[2] == placed.index();
      if (throughPlaced
          && board.marks().get(line[0]) == mark
          && board.marks().get(line[1]) == mark
          && board.marks().get(line[2]) == mark) {
        return true;
      }
    }
    return false;
  }

  private static Optional<Cell> free(Board board, List<Cell> candidates) {
    return candidates.stream().filter(c -> board.markAt(c) == Mark.EMPTY).findFirst();
  }
}
