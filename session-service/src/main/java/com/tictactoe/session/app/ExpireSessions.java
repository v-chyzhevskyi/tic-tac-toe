package com.tictactoe.session.app;

import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SimulationState;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Removes ended sessions after the finished TTL and never-started ones after the never-started TTL
 * (ADR-0007). A running session is never swept. The condition is re-checked inside each session's
 * atomic step, so a session started at the boundary is kept. Removal is a hard delete: an expired
 * id then gets the same 404 as an unknown one (AC-16).
 */
public class ExpireSessions {

  private final SessionRepository sessions;
  private final SessionFeed feed;
  private final Clock clock;
  private final Duration finishedTtl;
  private final Duration neverStartedTtl;

  public ExpireSessions(
      SessionRepository sessions,
      SessionFeed feed,
      Clock clock,
      Duration finishedTtl,
      Duration neverStartedTtl) {
    this.sessions = sessions;
    this.feed = feed;
    this.clock = clock;
    this.finishedTtl = finishedTtl;
    this.neverStartedTtl = neverStartedTtl;
  }

  /** Returns how many sessions were removed. */
  public int execute() {
    Instant now = clock.instant();
    List<UUID> removed = sessions.removeIf(session -> expired(session, now));
    removed.forEach(feed::close);
    return removed.size();
  }

  private boolean expired(Session session, Instant now) {
    if (session.state() == SimulationState.CREATED) {
      return !now.isBefore(session.createdAt().plus(neverStartedTtl));
    }
    return session.isEnded() && !now.isBefore(session.endedAt().plus(finishedTtl));
  }
}
