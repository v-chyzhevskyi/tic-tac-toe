package com.tictactoe.session.app;

import com.tictactoe.session.domain.Session;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** Port: where sessions live. Every change to one session is atomic. */
public interface SessionRepository {

  /**
   * Reserves a running slot, plus a model slot for a session with a model player, and stores the
   * new session in one step. Throws {@link
   * com.tictactoe.session.domain.SessionLimitReachedException} (checked first) or {@link
   * com.tictactoe.session.domain.ModelSessionLimitReachedException} and stores nothing.
   */
  Session create(Session session, int runningLimit, int modelLimit);

  Optional<Session> findById(UUID id);

  /**
   * Atomically replaces the session with {@code change}'s result. Never inserts an absent id: an
   * unknown id throws {@link com.tictactoe.session.domain.SessionNotFoundException}. The session's
   * slots are released inside the same step when it ends.
   */
  Session update(UUID id, UnaryOperator<Session> change);

  /**
   * Removes every session for which {@code expired} holds, re-checking it inside each session's
   * atomic step; a removed session that still held slots releases them. Returns the removed ids.
   */
  List<UUID> removeIf(Predicate<Session> expired);
}
