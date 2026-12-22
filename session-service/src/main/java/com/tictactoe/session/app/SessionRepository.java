package com.tictactoe.session.app;

import com.tictactoe.session.domain.Session;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** Port: where sessions live. Every change to one session is atomic. */
public interface SessionRepository {

  /**
   * Reserves an active slot and stores the new session in one step, or throws {@link
   * com.tictactoe.session.domain.SessionLimitReachedException} and stores nothing.
   */
  Session create(Session session, int limit);

  Optional<Session> findById(UUID id);

  /**
   * Atomically replaces the session with {@code change}'s result. Never inserts an absent id: an
   * unknown id throws {@link com.tictactoe.session.domain.SessionNotFoundException}. The active
   * slot is released inside the same step when the session ends.
   */
  Session update(UUID id, UnaryOperator<Session> change);
}
