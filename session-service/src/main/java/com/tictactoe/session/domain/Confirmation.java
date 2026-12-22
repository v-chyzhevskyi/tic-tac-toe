package com.tictactoe.session.domain;

import java.util.List;
import java.util.Objects;

/**
 * The engine's confirmation of a move, as the session reads it: the move and the ruling after it.
 */
public record Confirmation(
    int seq,
    Player player,
    Cell cell,
    Board board,
    GameStatus status,
    Player winner,
    List<Cell> winningLine) {

  public Confirmation {
    Objects.requireNonNull(player);
    Objects.requireNonNull(cell);
    Objects.requireNonNull(board);
    Objects.requireNonNull(status);
    winningLine = winningLine == null ? null : List.copyOf(winningLine);
  }
}
