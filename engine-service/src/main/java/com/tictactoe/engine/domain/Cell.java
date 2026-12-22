package com.tictactoe.engine.domain;

/** A cell on the 3×3 board, zero-based. Always on the board: off-board input is refused earlier. */
public record Cell(int row, int col) {

  public Cell {
    if (!onBoard(row, col)) {
      throw new IllegalArgumentException("cell off board: " + row + "," + col);
    }
  }

  public static boolean onBoard(int row, int col) {
    return row >= 0 && row <= 2 && col >= 0 && col <= 2;
  }

  int index() {
    return row * 3 + col;
  }
}
