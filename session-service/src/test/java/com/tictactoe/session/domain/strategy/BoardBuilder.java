package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Mark;
import java.util.ArrayList;
import java.util.List;

/** Reads a board from three rows such as {@code "XO.", ".X.", "..O"}. */
final class BoardBuilder {

  private BoardBuilder() {}

  static Board board(String... rows) {
    List<Mark> marks = new ArrayList<>();
    for (String row : rows) {
      for (char c : row.toCharArray()) {
        marks.add(
            switch (c) {
              case 'X' -> Mark.X;
              case 'O' -> Mark.O;
              default -> Mark.EMPTY;
            });
      }
    }
    return new Board(marks);
  }
}
