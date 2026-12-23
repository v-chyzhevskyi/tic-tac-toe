package com.tictactoe.session.config;

import com.tictactoe.session.app.SessionFeed;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextClosedEvent;

/**
 * On close, before any lifecycle stops (so before the web server's graceful wait): interrupts every
 * simulation and any model call in flight, so an interrupted wait makes no fallback move and no
 * engine call, then completes every open stream, so the server has no request left to wait for. The
 * service thus stops within 2 s even while a model player is thinking (spec §6 Shutdown).
 *
 * <p>A listener for the close, not a lifecycle: a context that is only stopped (the test context
 * cache pauses idle contexts) must keep its executors for when it starts again.
 */
class StopSimulationsFirst implements ApplicationListener<ContextClosedEvent> {

  private static final Logger log = LoggerFactory.getLogger(StopSimulationsFirst.class);

  private final List<ExecutorService> executors;
  private final SessionFeed feed;

  StopSimulationsFirst(List<ExecutorService> executors, SessionFeed feed) {
    this.executors = List.copyOf(executors);
    this.feed = feed;
  }

  @Override
  public void onApplicationEvent(ContextClosedEvent event) {
    executors.forEach(ExecutorService::shutdownNow);
    for (ExecutorService executor : executors) {
      try {
        if (!executor.awaitTermination(1, TimeUnit.SECONDS)) {
          log.warn("A simulation did not stop within 1 s of its interrupt");
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        break;
      }
    }
    feed.closeAll();
  }
}
