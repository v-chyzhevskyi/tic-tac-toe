package com.tictactoe.session.app;

import com.tictactoe.session.domain.Confirmation;
import java.util.UUID;

/** What one engine call came back with, classified for the simulation loop (ADR-0005). */
public sealed interface EngineOutcome {

  /** The engine created the game. */
  record Created(UUID gameId) implements EngineOutcome {}

  /** The engine confirmed the move (just applied, or the original confirmation of a retry). */
  record Confirmed(Confirmation confirmation) implements EngineOutcome {}

  /** The engine refused the request under a rule: its Problem {@code type} and {@code detail}. */
  record Refused(String rule, String message) implements EngineOutcome {}

  /** The engine does not know the game (404). */
  record GameLost() implements EngineOutcome {}

  /**
   * The engine rejected the request itself (a 4xx that is no game rule and no lost game: a
   * malformed move, or any 4xx to create a game). The same request would be rejected again, so it
   * is not retried; the session ends as engine unavailable.
   */
  record Rejected(int status) implements EngineOutcome {}

  /** No connection, no answer in time, an internal engine failure or an unreadable answer. */
  record Unavailable(String reason) implements EngineOutcome {}

  /** Whether the call may be retried within the budget. */
  default boolean retryable() {
    return this instanceof Unavailable;
  }
}
