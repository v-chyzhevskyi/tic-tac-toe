package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The running-session limit holds under simultaneous creates (its own context: a fresh counter).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "simulation.heartbeat=14s")
class SessionLimitSliceTest extends SliceTestSupport {

  @Test
  @Timeout(90) // a backstop: a lost request fails here, never hangs the build
  void exactlyOneHundredOfConcurrentCreatesAreAccepted() throws Exception {
    CountDownLatch go = new CountDownLatch(1);
    List<Integer> statuses = new ArrayList<>();
    try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<HttpResponse<String>>> futures = new ArrayList<>();
      for (int i = 0; i < 150; i++) {
        futures.add(
            pool.submit(() -> {
              go.await();
              return post(
                  "/api/v1/sessions", "{\"strategyX\":\"random\",\"strategyO\":\"random\"}");
            }));
      }
      go.countDown();
      for (Future<HttpResponse<String>> f : futures) {
        statuses.add(f.get(REQUEST_TIMEOUT.toSeconds(), TimeUnit.SECONDS).statusCode());
      }
    }

    assertThat(statuses.stream().filter(s -> s == 201)).hasSize(100);
    assertThat(statuses.stream().filter(s -> s == 422)).hasSize(50);
  }
}
