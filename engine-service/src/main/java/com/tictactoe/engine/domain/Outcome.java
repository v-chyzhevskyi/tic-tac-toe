package com.tictactoe.engine.domain;

import java.util.List;

/** The ruling on a board: status, plus winner and winning line iff won. */
record Outcome(GameStatus status, Player winner, List<Cell> winningLine) {

  private static final List<List<Cell>> LINES =
      List.of(
          line(0, 0, 0, 1, 0, 2),
          line(1, 0, 1, 1, 1, 2),
          line(2, 0, 2, 1, 2, 2),
          line(0, 0, 1, 0, 2, 0),
          line(0, 1, 1, 1, 2, 1),
          line(0, 2, 1, 2, 2, 2),
          line(0, 0, 1, 1, 2, 2),
          line(0, 2, 1, 1, 2, 0));

  static Outcome of(Board board) {
    for (List<Cell> line : LINES) {
      Mark first = board.markAt(line.get(0));
      if (first != Mark.EMPTY
          && first == board.markAt(line.get(1))
          && first == board.markAt(line.get(2))) {
        return new Outcome(GameStatus.WON, first == Mark.X ? Player.X : Player.O, line);
      }
    }
    return new Outcome(board.isFull() ? GameStatus.DRAW : GameStatus.IN_PROGRESS, null, null);
  }

  private static List<Cell> line(int r1, int c1, int r2, int c2, int r3, int c3) {
    return List.of(new Cell(r1, c1), new Cell(r2, c2), new Cell(r3, c3));
  }
}
