package com.tictactoe.session.domain;

/** The session's own lifecycle: CREATED → RUNNING → FINISHED | ERRORED. Not the game status. */
public enum SimulationState {
  CREATED,
  RUNNING,
  FINISHED,
  ERRORED
}
