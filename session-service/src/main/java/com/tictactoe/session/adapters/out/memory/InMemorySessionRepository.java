package com.tictactoe.session.adapters.out.memory;

import com.tictactoe.session.app.SessionRepository;
import com.tictactoe.session.domain.ModelSessionLimitReachedException;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionLimitReachedException;
import com.tictactoe.session.domain.SessionNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Sessions in a {@link ConcurrentHashMap}, plus the slot counts: sessions that are CREATED or
 * RUNNING, and those of them with a model player. Both are one value, so a create reserves both
 * slots or neither in one compare-and-set, with no window where another create sees a slot that is
 * about to be given back. Slots are released exactly once, inside the same {@code compute} that
 * ends the session.
 */
public class InMemorySessionRepository implements SessionRepository {

  /** Running = CREATED or RUNNING sessions; model = those of them with a model player. */
  private record Slots(int running, int model) {

    Slots plus(Session session) {
      return new Slots(running + 1, model + (session.hasModelPlayer() ? 1 : 0));
    }

    Slots minus(Session session) {
      return new Slots(running - 1, model - (session.hasModelPlayer() ? 1 : 0));
    }
  }

  private final ConcurrentMap<UUID, Session> sessions = new ConcurrentHashMap<>();
  private final AtomicReference<Slots> slots = new AtomicReference<>(new Slots(0, 0));

  @Override
  public Session create(Session session, int runningLimit, int modelLimit) {
    while (true) {
      Slots before = slots.get();
      if (before.running() >= runningLimit) {
        throw new SessionLimitReachedException();
      }
      if (session.hasModelPlayer() && before.model() >= modelLimit) {
        throw new ModelSessionLimitReachedException();
      }
      if (slots.compareAndSet(before, before.plus(session))) {
        break;
      }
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
                release(current);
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
              release(session);
            }
            removed.add(key);
            return null;
          });
    }
    return removed;
  }

  private void release(Session session) {
    slots.updateAndGet(s -> s.minus(session));
  }

  /** Sessions currently holding a running slot. */
  public int activeCount() {
    return slots.get().running();
  }

  /** Sessions currently holding a model slot. */
  public int modelCount() {
    return slots.get().model();
  }
}
