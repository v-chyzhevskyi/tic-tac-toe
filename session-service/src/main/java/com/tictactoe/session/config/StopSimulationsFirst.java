package com.tictactoe.session.config;

import com.tictactoe.session.app.SessionFeed;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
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
 * service thus stops within 2 s even while a model player is thinking (spec §6 Shutdown). All
 * executors share one wait, so a hang in one cannot double it.
 *
 * <p>A listener for the close, not a lifecycle: a context that is only stopped (the test context
 * cache pauses idle contexts) must keep its executors for when it starts again.
 */
class StopSimulationsFirst implements ApplicationListener<ContextClosedEvent> {

  private static final Logger log = LoggerFactory.getLogger(StopSimulationsFirst.class);

  private final Map<String, ExecutorService> executors;
  private final SessionFeed feed;
  private final Duration wait;

  /**
   * @param executors by the name the shutdown warning gives them, in shutdown order
   * @param wait the one wait shared by all executors for their tasks to stop
   */
  StopSimulationsFirst(Map<String, ExecutorService> executors, SessionFeed feed, Duration wait) {
    this.executors = new LinkedHashMap<>(executors);
    this.feed = feed;
    this.wait = wait;
  }

  @Override
  public void onApplicationEvent(ContextClosedEvent event) {
    executors.values().forEach(ExecutorService::shutdownNow);
    long deadline = System.nanoTime() + wait.toNanos();
    for (Map.Entry<String, ExecutorService> executor : executors.entrySet()) {
      try {
        long left = Math.max(deadline - System.nanoTime(), 0);
        if (!executor.getValue().awaitTermination(left, TimeUnit.NANOSECONDS)) {
          log.warn(
              "The {} executor did not stop within {} s of its interrupt",
              executor.getKey(),
              wait.toSeconds());
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        break;
      }
    }
    feed.closeAll();
  }
}
