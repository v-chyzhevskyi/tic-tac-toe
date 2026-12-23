package com.tictactoe.session.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.session.app.SessionFeed;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.support.GenericApplicationContext;

@ExtendWith(OutputCaptureExtension.class)
class StopSimulationsFirstTest {

  private final CountDownLatch release = new CountDownLatch(1);
  private final Map<String, ExecutorService> executors = new LinkedHashMap<>();

  @AfterEach
  void releaseTheStubbornTasks() {
    release.countDown();
    executors.values().forEach(ExecutorService::shutdownNow);
  }

  /** A task that ignores interrupts until the test releases it. */
  private ExecutorService stubborn(String name) throws InterruptedException {
    ExecutorService executor = Executors.newSingleThreadExecutor();
    CountDownLatch running = new CountDownLatch(1);
    executor.execute(() -> {
      running.countDown();
      while (release.getCount() > 0) {
        try {
          release.await();
        } catch (InterruptedException ignored) {
          // keeps running: the hang this listener must not wait on twice
        }
      }
    });
    assertThat(running.await(2, TimeUnit.SECONDS)).isTrue();
    executors.put(name, executor);
    return executor;
  }

  @Test
  void allExecutorsShareOneDeadlineAndTheWarningNamesTheOnesThatHang(CapturedOutput output)
      throws Exception {
    stubborn("simulation");
    stubborn("model call");
    StopSimulationsFirst listener =
        new StopSimulationsFirst(executors, new SessionFeed(), Duration.ofSeconds(1));

    long started = System.nanoTime();
    listener.onApplicationEvent(new ContextClosedEvent(new GenericApplicationContext()));
    Duration took = Duration.ofNanos(System.nanoTime() - started);

    assertThat(took).isBetween(Duration.ofMillis(900), Duration.ofMillis(1_400));
    assertThat(output.getOut())
        .contains("The simulation executor did not stop within 1 s of its interrupt")
        .contains("The model call executor did not stop within 1 s of its interrupt");
  }

  @Test
  void executorsThatStopReturnAtOnceWithNoWarning(CapturedOutput output) {
    executors.put("simulation", Executors.newSingleThreadExecutor());
    executors.put("model call", Executors.newVirtualThreadPerTaskExecutor());
    StopSimulationsFirst listener =
        new StopSimulationsFirst(executors, new SessionFeed(), Duration.ofSeconds(1));

    long started = System.nanoTime();
    listener.onApplicationEvent(new ContextClosedEvent(new GenericApplicationContext()));

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(300));
    assertThat(executors.values()).allMatch(ExecutorService::isTerminated);
    assertThat(output.getOut()).doesNotContain("did not stop");
  }
}
