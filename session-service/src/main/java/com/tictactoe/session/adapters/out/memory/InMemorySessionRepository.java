package com.tictactoe.session.adapters.out.memory;

import com.tictactoe.session.app.SessionRepository;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionLimitReachedException;
import com.tictactoe.session.domain.SessionNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Sessions in a {@link ConcurrentHashMap}, plus a counter of active (CREATED or RUNNING) sessions
 * for the running-session limit. A slot is released exactly once, inside the same {@code compute}
 * that ends the session.
 */
public class InMemorySessionRepository implements SessionRepository {

  private final ConcurrentMap<UUID, Session> sessions = new ConcurrentHashMap<>();
  private final AtomicInteger active = new AtomicInteger();

  @Override
  public Session create(Session session, int limit) {
    int before = active.getAndUpdate(n -> n < limit ? n + 1 : n);
    if (before >= limit) {
      throw new SessionLimitReachedException();
    }
    sessions.put(session.id(), session);
    return session;
  }

  @Override
  public Optional<Session> findById(UUID id) {
    return Optional.ofNullable(sessions.get(id));
  }

  @Override
  public Session update(UUID id, UnaryOperator<Session> change) {
    Session updated =
        sessions.computeIfPresent(
            id,
            (key, current) -> {
              Session next = change.apply(current);
              if (!current.isEnded() && next.isEnded()) {
                active.decrementAndGet();
              }
              return next;
            });
    if (updated == null) {
      throw new SessionNotFoundException();
    }
    return updated;
  }

  @Override
  public List<UUID> removeIf(Predicate<Session> expired) {
    List<UUID> removed = new ArrayList<>();
    for (UUID id : sessions.keySet()) {
      sessions.computeIfPresent(
          id,
          (key, session) -> {
            if (!expired.test(session)) {
              return session;
            }
            if (!session.isEnded()) {
              active.decrementAndGet();
            }
            removed.add(key);
            return null;
          });
    }
    return removed;
  }

  /** Sessions currently holding a slot. */
  public int activeCount() {
    return active.get();
  }
}
