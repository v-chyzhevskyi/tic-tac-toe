package com.tictactoe.engine.adapters.in.web;

/** A submission is malformed: the player or the cell is missing, or {@code seq < 1}. */
class InvalidMoveRequestException extends RuntimeException {

  InvalidMoveRequestException() {
    super(null, null, false, false);
  }
}
