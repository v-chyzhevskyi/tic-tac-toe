package com.tictactoe.session.domain;

/** The running-session limit is reached; no session was created (AC-03). */
public final class SessionLimitReachedException extends RuntimeException {

  public SessionLimitReachedException() {
    super("Too many games are running. Try again shortly.", null, false, false);
  }
}
