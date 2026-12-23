package com.tictactoe.session.app;

import com.tictactoe.session.domain.Session;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Replay-then-live fan-out of a session's events (ADR-0006). Subscribing (snapshot + register) and
 * publishing (append + send) hold the same per-session lock, so every move reaches a subscriber
 * exactly once: in the replay or in the live feed. The feed never reads the repository itself: the
 * caller passes the snapshot read or the append, and it runs under the lock.
 */
public class SessionFeed {

  private static final Logger log = LoggerFactory.getLogger(SessionFeed.class);

  private final ConcurrentMap<UUID, Channel> channels = new ConcurrentHashMap<>();

  private static final class Channel {
    final ReentrantLock lock = new ReentrantLock();
    final List<FeedSubscriber> subscribers = new ArrayList<>();
  }

  /**
   * Replays the moves after {@code lastSeenSeq} from {@code snapshot}, then registers the
   * subscriber for live events — or, if the session has ended, sends its terminal event and
   * completes. An exception from {@code snapshot} (unknown session) propagates before anything is
   * sent.
   */
  public void subscribe(
      UUID sessionId, int lastSeenSeq, Supplier<Session> snapshot, FeedSubscriber subscriber) {
    Channel channel = channels.computeIfAbsent(sessionId, id -> new Channel());
    channel.lock.lock();
    try {
      Session session = snapshot.get();
      int size = session.confirmedMoves().size();
      try {
        for (int seq = Math.max(lastSeenSeq, 0) + 1; seq <= size; seq++) {
          subscriber.send(FeedEvent.moveOf(session, seq));
        }
        if (session.isEnded()) {
          subscriber.send(FeedEvent.terminalOf(session));
          subscriber.complete();
          dropIfIdle(sessionId, channel);
          return;
        }
      } catch (Exception e) {
        log.debug("Subscriber failed during replay: {}", e.toString());
        subscriber.complete();
        return;
      }
      channel.subscribers.add(subscriber);
    } catch (RuntimeException e) {
      dropIfIdle(sessionId, channel);
      throw e;
    } finally {
      channel.lock.unlock();
    }
  }

  /**
   * Runs {@code append} (which records one confirmed move) under the lock and sends that move to
   * every subscriber. If the move ended the game, sends {@code finished} and completes them all.
   */
  public Session publishMove(UUID sessionId, Supplier<Session> append) {
    Channel channel = channels.computeIfAbsent(sessionId, id -> new Channel());
    channel.lock.lock();
    try {
      Session session = append.get();
      fanOut(channel, FeedEvent.moveOf(session, session.confirmedMoves().size()));
      if (session.isEnded()) {
        terminate(sessionId, channel, session);
      }
      return session;
    } finally {
      channel.lock.unlock();
    }
  }

  /**
   * Runs {@code end} (which ends the session) under the lock, sends its terminal event, completes.
   */
  public Session publishEnd(UUID sessionId, Supplier<Session> end) {
    Channel channel = channels.computeIfAbsent(sessionId, id -> new Channel());
    channel.lock.lock();
    try {
      Session session = end.get();
      terminate(sessionId, channel, session);
      return session;
    } finally {
      channel.lock.unlock();
    }
  }

  private void terminate(UUID sessionId, Channel channel, Session session) {
    fanOut(channel, FeedEvent.terminalOf(session));
    channel.subscribers.forEach(FeedSubscriber::complete);
    channel.subscribers.clear();
    channels.remove(sessionId, channel);
  }

  private static void fanOut(Channel channel, FeedEvent event) {
    channel.subscribers.removeIf(subscriber -> {
      try {
        subscriber.send(event);
        return false;
      } catch (Exception e) {
        log.debug("Dropping a subscriber whose send failed: {}", e.toString());
        subscriber.complete();
        return true;
      }
    });
  }

  /** Only for a session that has ended or does not exist: no publish can follow. */
  private void dropIfIdle(UUID sessionId, Channel channel) {
    if (channel.subscribers.isEmpty()) {
      channels.remove(sessionId, channel);
    }
  }

  /**
   * Completes every open stream, with no event: at shutdown, once the simulations are stopped, so
   * the server never waits on a stream that would otherwise stay open (spec §6 Shutdown).
   */
  public void closeAll() {
    List.copyOf(channels.keySet()).forEach(this::close);
  }

  /** Completes every follower of a session that no longer exists (removed by retention). */
  public void close(UUID sessionId) {
    Channel channel = channels.remove(sessionId);
    if (channel == null) {
      return;
    }
    channel.lock.lock();
    try {
      channel.subscribers.forEach(FeedSubscriber::complete);
      channel.subscribers.clear();
    } finally {
      channel.lock.unlock();
    }
  }

  /**
   * Drops a subscriber that went away on its own (client disconnect, timeout). The channel itself
   * stays until the session ends: removing it while a publisher waits on its lock would let a new
   * subscriber take a different lock and miss that move.
   */
  public void unsubscribe(UUID sessionId, FeedSubscriber subscriber) {
    Channel channel = channels.get(sessionId);
    if (channel == null) {
      return;
    }
    channel.lock.lock();
    try {
      channel.subscribers.remove(subscriber);
    } finally {
      channel.lock.unlock();
    }
  }
}
