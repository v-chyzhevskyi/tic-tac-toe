package com.tictactoe.engine.domain;

/** The two players. X moves first, so the player of move {@code seq} is fixed by its parity. */
public enum Player {
  X,
  O;

  /** X for odd move numbers, O for even ones. */
  public static Player ofSeq(int seq) {
    return seq % 2 == 1 ? X : O;
  }

  Mark mark() {
    return this == X ? Mark.X : Mark.O;
  }
}
