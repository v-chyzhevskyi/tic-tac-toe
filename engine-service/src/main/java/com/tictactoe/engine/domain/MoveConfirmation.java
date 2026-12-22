package com.tictactoe.engine.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The engine's ruling on an applied move. Built once and replayed verbatim on an identical retry.
 */
public record MoveConfirmation(
    UUID gameId,
    int seq,
    Player player,
    Cell cell,
    Board board,
    GameStatus status,
    Player winner,
    List<Cell> winningLine,
    Instant appliedAt) {

  public MoveConfirmation {
    Objects.requireNonNull(gameId);
    Objects.requireNonNull(player);
    Objects.requireNonNull(cell);
    Objects.requireNonNull(board);
    Objects.requireNonNull(status);
    Objects.requireNonNull(appliedAt);
    boolean won = status == GameStatus.WON;
    if (won != (winner != null) || won != (winningLine != null && winningLine.size() == 3)) {
      throw new IllegalArgumentException("winner and winning line are set iff the game is won");
    }
    winningLine = winningLine == null ? null : List.copyOf(winningLine);
  }
}
