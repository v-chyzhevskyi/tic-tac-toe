package com.tictactoe.session.domain;

/** The session's own copy of the players (ADR-0002). X moves first. */
public enum Player {
  X,
  O;

  /** X for odd move numbers, O for even ones. */
  public static Player ofSeq(int seq) {
    return seq % 2 == 1 ? X : O;
  }

  public Player opponent() {
    return this == X ? O : X;
  }

  public Mark mark() {
    return this == X ? Mark.X : Mark.O;
  }
}
