package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.session.SessionApplication;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Shutdown while a model player is thinking, with the page's stream open: the service stops within
 * 2 s, no fallback move is made and the engine is not called for that move (spec §6 Shutdown). It
 * boots its own service with the production thinking budget, so it can close it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ModelShutdownSliceTest extends SliceTestSupport {

  private ConfigurableApplicationContext service;

  @AfterEach
  void closeService() {
    if (service != null) {
      service.close();
    }
  }

  private void bootService() {
    SpringApplication app = new SpringApplication(SessionApplication.class);
    service =
        app.run(
            "--server.port=0",
            "--engine.base-url=" + ENGINE.baseUrl(),
            "--simulation.pace=500ms",
            "--model.base-url=" + PROVIDER.baseUrl(),
            "--model.api-key=" + KEY.value(),
            "--model.offered[0]=test/model-a",
            "--model.default=test/model-a",
            "--model.thinking-time=10s",
            "--model.attempt-limit=5s");
    port = ((WebServerApplicationContext) service).getWebServer().getPort();
  }

  @Test
  void closingWhileTheModelThinksStopsWithinTwoSecondsWithNoMoveAndNoEngineCall() throws Exception {
    bootService();
    PROVIDER_STUB.delay(Duration.ofSeconds(30));
    String id = createWith(MODEL_VS_RANDOM);
    BlockingQueue<Event> queue = open(id);
    assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);
    long waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (PROVIDER_STUB.requests().isEmpty() && System.nanoTime() < waitUntil) {
      Thread.sleep(20);
    }
    assertThat(PROVIDER_STUB.requests()).hasSize(1);
    String gameId = details(id).get("gameId").asString();

    long t0 = System.nanoTime();
    service.close();
    long closedMs = (System.nanoTime() - t0) / 1_000_000;

    Thread.sleep(300);
    List<Event> events = new ArrayList<>();
    queue.drainTo(events);
    assertThat(closedMs).isLessThanOrEqualTo(2_000L);
    assertThat(events).noneMatch(e -> e.name().equals("move"));
    assertThat(STUB.callsFor(gameId, 1)).isEmpty();
    assertThat(PROVIDER_STUB.requests()).hasSize(1);
  }
}
