package com.tictactoe.engine.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Nine marks, row-major (index = row × 3 + col). Immutable. */
public record Board(List<Mark> marks) {

  private static final Board EMPTY = new Board(Collections.nCopies(9, Mark.EMPTY));

  public Board {
    if (marks.size() != 9) {
      throw new IllegalArgumentException("a board has 9 cells");
    }
    marks = List.copyOf(marks);
  }

  public static Board empty() {
    return EMPTY;
  }

  public Mark markAt(Cell cell) {
    return marks.get(cell.index());
  }

  public boolean isFull() {
    return !marks.contains(Mark.EMPTY);
  }

  /** A new board with {@code player}'s mark on {@code cell}. */
  public Board with(Cell cell, Player player) {
    List<Mark> next = new ArrayList<>(marks);
    next.set(cell.index(), player.mark());
    return new Board(next);
  }
}
