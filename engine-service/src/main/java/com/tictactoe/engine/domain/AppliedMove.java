package com.tictactoe.engine.domain;

import java.util.Objects;

/** A move the engine applied, with the confirmation it answered at the time. */
public record AppliedMove(int seq, Player player, Cell cell, MoveConfirmation confirmation) {

  public AppliedMove {
    Objects.requireNonNull(cell);
    Objects.requireNonNull(confirmation);
    if (player != Player.ofSeq(seq)) {
      throw new IllegalArgumentException("the player of a move is fixed by its number");
    }
  }
}
