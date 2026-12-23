package com.tictactoe.session.app;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.Player;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * What the language model is shown for one attempt (sad §8 Prompt content): the board with its
 * cells numbered 1–9 row by row, the player's mark, the empty cells, the strict answer form and, on
 * a retry, why the last answer was unusable. Nothing else: no ids, no personal data.
 *
 * @param lastUnusableReason the system's own reason the previous answer was unusable, or null
 */
public record ModelPrompt(Board board, Player me, String lastUnusableReason) {

  public ModelPrompt {
    Objects.requireNonNull(board);
    Objects.requireNonNull(me);
  }

  public String system() {
    return "You are playing tic-tac-toe. Reply with only a JSON object {\"cell\": n}, where n is"
        + " the number of one empty cell, 1 to 9. No other text.";
  }

  public String user() {
    StringBuilder text = new StringBuilder("The board, cells numbered 1 to 9 row by row:\n");
    for (int row = 0; row < 3; row++) {
      StringJoiner line = new StringJoiner(" | ");
      for (int col = 0; col < 3; col++) {
        Cell cell = new Cell(row, col);
        Mark mark = board.markAt(cell);
        line.add(mark == Mark.EMPTY ? Integer.toString(cell.index() + 1) : mark.name());
      }
      text.append(line).append('\n');
    }
    text.append("You are ").append(me.name()).append(".\n");
    StringJoiner empty = new StringJoiner(", ");
    board.emptyCells().forEach(cell -> empty.add(Integer.toString(cell.index() + 1)));
    text.append("Empty cells: ").append(empty).append('\n');
    if (lastUnusableReason != null) {
      text.append("Your last answer was unusable: ").append(lastUnusableReason).append(".\n");
    }
    text.append("Reply with only {\"cell\": n}, n one of the empty cells.");
    return text.toString();
  }
}
