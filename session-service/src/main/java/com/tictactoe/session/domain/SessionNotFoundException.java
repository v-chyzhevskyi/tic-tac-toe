package com.tictactoe.session.domain;

/**
 * No such session: unknown, made-up or removed by retention. Deliberately carries no id, so every
 * unknown id is answered identically (AC-16).
 */
public final class SessionNotFoundException extends RuntimeException {

  public SessionNotFoundException() {
    super("This session does not exist or is no longer available.", null, false, false);
  }
}
