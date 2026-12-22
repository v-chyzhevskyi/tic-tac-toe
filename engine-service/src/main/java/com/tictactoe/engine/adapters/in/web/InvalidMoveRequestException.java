package com.tictactoe.engine.adapters.in.web;

/** A submission is malformed: a field is missing or {@code seq < 1}. */
class InvalidMoveRequestException extends RuntimeException {

  InvalidMoveRequestException() {
    super(null, null, false, false);
  }
}
