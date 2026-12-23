package com.tictactoe.session.adapters.in.web;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.tictactoe.session.app.SessionRepository;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionFixtures;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A stream that reaches its timeout ends like any finished stream: quietly, with no error. */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"simulation.stream-timeout=500ms", "simulation.heartbeat=1m"})
class SessionStreamTimeoutTest {

  static final WireMockServer ENGINE =
      new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));

  static {
    ENGINE.start();
  }

  @DynamicPropertySource
  static void engineUrl(DynamicPropertyRegistry registry) {
    registry.add("engine.base-url", ENGINE::baseUrl);
  }

  @AfterAll
  static void stopEngine() {
    ENGINE.stop();
  }

  @Value("${local.server.port}")
  int port;

  @Autowired SessionRepository sessions;

  @Test
  void aStreamThatTimesOutEndsCleanlyWithoutAnErrorLog(CapturedOutput output) throws Exception {
    Session created =
        sessions.create(
            Session.create(
                UUID.randomUUID(),
                SessionFixtures.RANDOM,
                null,
                SessionFixtures.RANDOM,
                null,
                Instant.now()),
            100,
            5);
    HttpResponse<InputStream> response =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(
                        URI.create(
                            "http://localhost:"
                                + port
                                + "/api/v1/sessions/"
                                + created.id()
                                + "/events"))
                    .header("Accept", "text/event-stream")
                    .timeout(Duration.ofSeconds(10))
                    .build(),
                HttpResponse.BodyHandlers.ofInputStream());
    assertThat(response.statusCode()).isEqualTo(200);

    List<String> lines = new ArrayList<>();
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        lines.add(line);
      }
    }
    Thread.sleep(200); // let any late error handling reach the log

    assertThat(lines).noneMatch(l -> l.contains("problem") || l.contains("Internal Server Error"));
    assertThat(output.getAll())
        .doesNotContain("Unexpected session-service failure")
        .doesNotContain("AsyncRequestTimeoutException");
  }
}
