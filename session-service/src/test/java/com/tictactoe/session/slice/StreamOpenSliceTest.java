package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * At the default 15 s heartbeat, a stream of a session with nothing to send yet still opens at
 * once: the page leaves "Connecting…" without waiting for the first move or keep-alive.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StreamOpenSliceTest extends SliceTestSupport {

  @Test
  void anIdleStreamOpensWithinOneSecond() throws Exception {
    String id = create("random", "random"); // CREATED: no move, no terminal event to replay
    HttpRequest request =
        HttpRequest.newBuilder(uri("/api/v1/sessions/" + id + "/events"))
            .header("Accept", "text/event-stream")
            .timeout(Duration.ofSeconds(5))
            .build();

    HttpResponse<?> response =
        http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).get(1, TimeUnit.SECONDS);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(type -> assertThat(type).startsWith("text/event-stream"));
  }
}
