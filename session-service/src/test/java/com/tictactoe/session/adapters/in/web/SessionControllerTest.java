package com.tictactoe.session.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "simulation.session-limit=40")
class SessionControllerTest {

  static final WireMockServer ENGINE = new WireMockServer(options().dynamicPort());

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

  private final HttpClient http = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();

  @BeforeEach
  void engineIsDown() {
    // The background game is not under test here: every engine call fails fast.
    ENGINE.resetAll();
    ENGINE.stubFor(
        WireMock.post(urlPathMatching("/api/v1/games.*")).willReturn(aResponse().withStatus(503)));
  }

  @Test
  void listsTheOfferedStrategies() throws Exception {
    HttpResponse<String> response = get("/api/v1/strategies");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(json.readTree(response.body()).get("strategies").toString())
        .isEqualTo("[\"random\",\"rule-based\"]");
  }

  @Test
  void createReturns201WithLocationAndACreatedSession() throws Exception {
    HttpResponse<String> response = create("rule-based", "random");

    assertThat(response.statusCode()).isEqualTo(201);
    JsonNode s = json.readTree(response.body());
    String id = s.get("id").asString();
    assertThat(UUID.fromString(id)).isNotNull();
    assertThat(response.headers().firstValue("Location")).hasValue("/api/v1/sessions/" + id);
    assertThat(s.get("strategyX").asString()).isEqualTo("rule-based");
    assertThat(s.get("strategyO").asString()).isEqualTo("random");
    assertThat(s.get("state").asString()).isEqualTo("CREATED");
    assertThat(s.get("gameId").isNull()).isTrue();
    assertThat(s.get("board")).hasSize(9);
    assertThat(s.get("board").get(0).asString()).isEqualTo("EMPTY");
    assertThat(s.get("gameStatus").asString()).isEqualTo("IN_PROGRESS");
    assertThat(s.get("winner").isNull()).isTrue();
    assertThat(s.get("winningLine").isNull()).isTrue();
    assertThat(s.get("moves")).isEmpty();
    assertThat(s.get("error").isNull()).isTrue();
    for (String key : List.of("languageModelX", "languageModelO", "startedAt", "endedAt")) {
      assertThat(s.has(key)).as(key).isTrue();
      assertThat(s.get(key).isNull()).as(key).isTrue();
    }
  }

  @Test
  void getReturnsTheSessionDetails() throws Exception {
    String id = newSession();

    HttpResponse<String> response = get("/api/v1/sessions/" + id);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(json.readTree(response.body()).get("id").asString()).isEqualTo(id);
  }

  @Test
  void startReturns202RunningAtOnceEvenWithTheEngineDown() throws Exception {
    String id = newSession();

    HttpResponse<String> response = post("/api/v1/sessions/" + id + "/start", null);

    // How fast is measured as a p95 in startP95IsWithin300ms; one sample would only flake.
    assertThat(response.statusCode()).isEqualTo(202);
    assertThat(json.readTree(response.body()).get("state").asString()).isEqualTo("RUNNING");
  }

  @Test
  void startP95IsWithin300ms() throws Exception {
    List<Long> millis = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      String id = newSession();
      long t0 = System.nanoTime();
      assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);
      millis.add((System.nanoTime() - t0) / 1_000_000);
    }
    millis.sort(null);

    assertThat(millis.get(18)).isLessThanOrEqualTo(300);
  }

  @Test
  void aSecondStartIs409() throws Exception {
    String id = newSession();
    post("/api/v1/sessions/" + id + "/start", null);

    HttpResponse<String> again = post("/api/v1/sessions/" + id + "/start", null);

    assertProblem(again, 409, "session-already-started", "session.already_started");
    assertThat(json.readTree(again.body()).get("detail").asString())
        .isEqualTo("A session plays its game only once.");
  }

  @Test
  void anUnknownStrategyIs422WithTheOfferedList() throws Exception {
    for (String bad : List.of("minimax", "", "Random")) {
      HttpResponse<String> response = create(bad, "random");

      assertProblem(response, 422, "unknown-strategy", "session.unknown_strategy");
      JsonNode p = json.readTree(response.body());
      assertThat(p.get("detail").asString())
          .isEqualTo("That strategy is not offered. Available strategies: random, rule-based.");
      assertThat(p.get("availableStrategies").toString()).isEqualTo("[\"random\",\"rule-based\"]");
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"strategyX\":\"random\"}",
        "{\"strategyO\":\"random\"}",
        "{\"strategyX\":\"random\",\"strategyO\":\"random\",\"extra\":1}",
        "not json",
        ""
      })
  void aMalformedCreateIs400(String body) throws Exception {
    HttpResponse<String> response = post("/api/v1/sessions", body);

    assertProblem(response, 400, "invalid-request", "session.invalid_request");
    assertThat(json.readTree(response.body()).get("detail").asString())
        .isEqualTo("Both strategyX and strategyO are required.");
  }

  @Test
  void everyUnknownSessionGetsTheSameByteIdentical404() throws Exception {
    List<HttpResponse<String>> responses =
        List.of(
            get("/api/v1/sessions/" + UUID.randomUUID()),
            get("/api/v1/sessions/" + UUID.randomUUID()),
            get("/api/v1/sessions/not-a-uuid"),
            post("/api/v1/sessions/" + UUID.randomUUID() + "/start", null),
            post("/api/v1/sessions/not-a-uuid/start", null));

    for (HttpResponse<String> r : responses) {
      assertProblem(r, 404, "session-not-found", "session.not_found");
      assertThat(r.body()).isEqualTo(responses.getFirst().body());
    }
    assertThat(json.readTree(responses.getFirst().body()).get("detail").asString())
        .isEqualTo("This session does not exist or is no longer available.");
  }

  @Test
  void thereIsNoWayToPlaceAMoveOrListSessions() throws Exception {
    String id = newSession();

    assertThat(post("/api/v1/sessions/" + id + "/moves", "{\"row\":0,\"col\":0}").statusCode())
        .isIn(404, 405);
    assertThat(get("/api/v1/sessions").statusCode()).isIn(404, 405);
  }

  @Test
  @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
  void theRunningSessionLimitRefusesTheNextCreate() throws Exception {
    HttpResponse<String> response = null;
    for (int i = 0; i <= 40; i++) {
      response = create("random", "random");
      if (response.statusCode() != 201) {
        break;
      }
    }

    assertProblem(response, 422, "session-limit-reached", "session.limit_reached");
    assertThat(json.readTree(response.body()).get("detail").asString())
        .isEqualTo("Too many games are running. Try again shortly.");
  }

  private void assertProblem(HttpResponse<String> response, int status, String type, String code)
      throws Exception {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(ct -> assertThat(ct).startsWith("application/problem+json"));
    JsonNode p = json.readTree(response.body());
    assertThat(p.get("type").asString()).isEqualTo("urn:tictactoe:problem:" + type);
    assertThat(p.get("status").asInt()).isEqualTo(status);
    assertThat(p.get("code").asString()).isEqualTo(code);
    assertThat(p.get("title").asString()).isNotBlank();
    assertThat(p.has("instance")).isFalse();
  }

  private String newSession() throws Exception {
    return json.readTree(create("rule-based", "random").body()).get("id").asString();
  }

  private HttpResponse<String> create(String x, String o) throws Exception {
    return post("/api/v1/sessions", "{\"strategyX\":\"%s\",\"strategyO\":\"%s\"}".formatted(x, o));
  }

  private HttpResponse<String> get(String path) throws Exception {
    return http.send(
        HttpRequest.newBuilder(uri(path)).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String path, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (body == null) {
      request.POST(HttpRequest.BodyPublishers.noBody());
    } else {
      request.header("Content-Type", "application/json");
      request.POST(HttpRequest.BodyPublishers.ofString(body));
    }
    return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
