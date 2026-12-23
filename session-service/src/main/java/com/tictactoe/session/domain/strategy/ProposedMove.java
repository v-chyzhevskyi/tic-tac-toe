package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.MoveOrigin;
import java.util.Objects;

/**
 * A strategy's choice before the engine rules on it: the cell and where it came from (ADR-0002).
 * Becomes a confirmed move, or is dropped.
 */
public record ProposedMove(Cell cell, MoveOrigin origin) {

  public ProposedMove {
    Objects.requireNonNull(cell);
    Objects.requireNonNull(origin);
  }
}
