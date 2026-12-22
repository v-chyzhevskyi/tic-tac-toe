package com.tictactoe.session.app;

import com.tictactoe.session.domain.Session;
import java.time.Clock;
import java.util.UUID;

/**
 * CREATED → RUNNING as a compare-and-set inside the session's atomic update, then launches the game
 * once, outside the lock. Returns without waiting for the game (ADR-0004).
 */
public class StartSimulation {

  private final SessionRepository sessions;
  private final SimulationLauncher launcher;
  private final Clock clock;

  public StartSimulation(SessionRepository sessions, SimulationLauncher launcher, Clock clock) {
    this.sessions = sessions;
    this.launcher = launcher;
    this.clock = clock;
  }

  public Session execute(UUID sessionId) {
    Session started = sessions.update(sessionId, session -> session.start(clock.instant()));
    launcher.launch(sessionId);
    return started;
  }
}
