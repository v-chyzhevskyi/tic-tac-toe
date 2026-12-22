package com.tictactoe.session.domain;

/** A cell on the 3×3 board, zero-based (session copy). */
public record Cell(int row, int col) {

  public Cell {
    if (row < 0 || row > 2 || col < 0 || col > 2) {
      throw new IllegalArgumentException("cell off board: " + row + "," + col);
    }
  }

  public static Cell ofIndex(int index) {
    return new Cell(index / 3, index % 3);
  }

  public int index() {
    return row * 3 + col;
  }
}
