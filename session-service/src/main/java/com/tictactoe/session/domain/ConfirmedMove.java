package com.tictactoe.session.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A move the engine confirmed, with when the session received that confirmation and where its cell
 * came from.
 */
public record ConfirmedMove(
    int seq, Player player, Cell cell, Instant confirmedAt, MoveOrigin origin) {

  public ConfirmedMove {
    if (seq < 1 || seq > 9) {
      throw new IllegalArgumentException("seq is 1..9");
    }
    Objects.requireNonNull(player);
    Objects.requireNonNull(cell);
    Objects.requireNonNull(confirmedAt);
    Objects.requireNonNull(origin);
  }
}
