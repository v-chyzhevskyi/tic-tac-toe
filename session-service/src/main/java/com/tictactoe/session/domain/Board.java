package com.tictactoe.session.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

/** Nine marks, row-major (session copy). Immutable. */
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

  /** Empty cells in row-major order. */
  public List<Cell> emptyCells() {
    return IntStream.range(0, 9)
        .filter(i -> marks.get(i) == Mark.EMPTY)
        .mapToObj(Cell::ofIndex)
        .toList();
  }

  public Board with(Cell cell, Player player) {
    List<Mark> next = new ArrayList<>(marks);
    next.set(cell.index(), player.mark());
    return new Board(next);
  }
}
