package com.tictactoe.session.domain;

/** Only a created session can be started (AC-18). */
public final class SessionAlreadyStartedException extends RuntimeException {

  public SessionAlreadyStartedException() {
    super("A session plays its game only once.", null, false, false);
  }
}
