package com.tictactoe.session.adapters.in.web;

import com.tictactoe.session.app.GetSession;
import com.tictactoe.session.app.SessionFeed;
import com.tictactoe.session.config.SimulationProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * A session's live event stream (ADR-0006). An unknown session is refused with the shared 404
 * before any stream opens (AC-16). On subscribe the feed replays the confirmed moves after {@code
 * Last-Event-ID}, then continues live; an ended session gets its terminal event and the stream
 * completes.
 */
@RestController
class SessionStreamController implements AutoCloseable {

  /** EventSource reconnects with Last-Event-ID after this, which is harmless. */
  private static final Duration STREAM_TIMEOUT = Duration.ofMinutes(10);

  private final GetSession getSession;
  private final SessionFeed feed;
  private final Duration heartbeat;
  private final ScheduledExecutorService heartbeats =
      Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory());

  SessionStreamController(
      GetSession getSession, SessionFeed feed, SimulationProperties simulation) {
    this.getSession = getSession;
    this.feed = feed;
    this.heartbeat = simulation.heartbeat();
  }

  @GetMapping(
      value = "/api/v1/sessions/{sessionId}/events",
      produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter stream(
      @PathVariable UUID sessionId,
      @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId) {
    return SessionController.withSessionId(
        sessionId,
        () -> {
          getSession.execute(sessionId); // unknown → the shared 404, before a stream opens
          SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT.toMillis());
          SseFeedSubscriber subscriber = new SseFeedSubscriber(emitter);
          ScheduledFuture<?> keepAlive =
              heartbeats.scheduleAtFixedRate(
                  () -> beat(sessionId, subscriber, emitter),
                  heartbeat.toMillis(),
                  heartbeat.toMillis(),
                  TimeUnit.MILLISECONDS);
          Runnable cleanup =
              () -> {
                keepAlive.cancel(false);
                feed.unsubscribe(sessionId, subscriber);
              };
          emitter.onCompletion(cleanup);
          emitter.onTimeout(cleanup);
          emitter.onError(error -> cleanup.run());
          try {
            // One comment first, on this thread and before any replay: it commits the response,
            // so a stream with nothing to send yet opens now, not one heartbeat later.
            subscriber.heartbeat();
            feed.subscribe(
                sessionId, parse(lastEventId), () -> getSession.execute(sessionId), subscriber);
          } catch (IOException e) {
            keepAlive.cancel(false);
            throw new UncheckedIOException(e);
          } catch (RuntimeException e) {
            keepAlive.cancel(false);
            throw e;
          }
          return emitter;
        });
  }

  private void beat(UUID sessionId, SseFeedSubscriber subscriber, SseEmitter emitter) {
    try {
      subscriber.heartbeat();
    } catch (IOException | IllegalStateException e) {
      feed.unsubscribe(sessionId, subscriber);
      emitter.completeWithError(e);
    }
  }

  /** The last seen move number; anything unparseable counts as absent (replay all). */
  private static int parse(String lastEventId) {
    if (lastEventId == null) {
      return 0;
    }
    try {
      return Math.max(0, Integer.parseInt(lastEventId.strip()));
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  @Override
  public void close() {
    heartbeats.shutdownNow();
  }
}
