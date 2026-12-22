package com.tictactoe.session.app;

import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionNotFoundException;
import java.util.UUID;

/** One session's details. */
public class GetSession {

  private final SessionRepository sessions;

  public GetSession(SessionRepository sessions) {
    this.sessions = sessions;
  }

  public Session execute(UUID sessionId) {
    return sessions.findById(sessionId).orElseThrow(SessionNotFoundException::new);
  }
}
