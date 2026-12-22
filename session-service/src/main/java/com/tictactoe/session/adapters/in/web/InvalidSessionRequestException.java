package com.tictactoe.session.adapters.in.web;

/** A create request is malformed: a strategy field is missing. */
class InvalidSessionRequestException extends RuntimeException {

  InvalidSessionRequestException() {
    super(null, null, false, false);
  }
}
