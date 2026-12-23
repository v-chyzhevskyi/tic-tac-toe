package com.tictactoe.session.slice;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.tictactoe.session.SentinelKey;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.IntPredicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Session slice fixture: the real session service (EngineClient, RetryBudget, SimulationRunner,
 * SSE) against a WireMock engine and a loopback stub provider, at a 0.5 s pace (a slice that never
 * depends on the pace, and whose engine never fails, imports {@link NoPaceConfig} instead), with an
 * SSE reader. Every context gets the model settings explicitly (ADR-0007): a generated sentinel key
 * and the stub's loopback URL, so a key in the environment never changes a result. A no-key test
 * overrides {@code model.api-key} with an empty value in its own {@code @DynamicPropertySource}.
 */
abstract class SliceTestSupport {

  static final StubEngine STUB = new StubEngine();
  static final WireMockServer ENGINE =
      new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1").extensions(STUB));

  static final SentinelKey KEY = SentinelKey.generate();
  static final StubProvider PROVIDER_STUB = new StubProvider();
  // Delayed answers are served asynchronously, so answers held for seconds (and calls the session
  // already cut) never exhaust the stub's threads for the next test.
  static final WireMockServer PROVIDER =
      new WireMockServer(
          options()
              .dynamicPort()
              .bindAddress("127.0.0.1")
              .containerThreads(64)
              .asynchronousResponseEnabled(true)
              .asynchronousResponseThreads(32)
              .extensions(PROVIDER_STUB));

  static {
    ENGINE.start();
    ENGINE.stubFor(
        any(urlPathMatching("/api/v1/games.*"))
            .willReturn(aResponse().withTransformers(StubEngine.NAME)));
    PROVIDER.start();
    PROVIDER.stubFor(
        WireMock.post(urlPathEqualTo(StubProvider.PATH))
            .willReturn(aResponse().withTransformers(StubProvider.NAME)));
  }

  @DynamicPropertySource
  static void engineUrl(DynamicPropertyRegistry registry) {
    registry.add("engine.base-url", ENGINE::baseUrl);
    registry.add("simulation.pace", () -> "500ms");
    registry.add("model.base-url", PROVIDER::baseUrl);
    registry.add("model.api-key", KEY::value);
    registry.add("model.offered[0]", () -> "test/model-a");
    registry.add("model.offered[1]", () -> "test/model-b");
    registry.add("model.default", () -> "test/model-a");
    // Short budgets keep model games quick; both are at their lower bounds' neighbourhood.
    registry.add("model.thinking-time", () -> "2s");
    registry.add("model.attempt-limit", () -> "1s");
  }

  @Value("${local.server.port}")
  int port;

  /**
   * Plain HTTP/1.1, as the service's own clients use (no h2c upgrade attempt on every new
   * connection), with a connect timeout. {@link #get} and {@link #post} also bound each exchange,
   * so a request the server never answers fails the test instead of hanging the build.
   */
  final HttpClient http =
      HttpClient.newBuilder()
          .version(HttpClient.Version.HTTP_1_1)
          .connectTimeout(Duration.ofSeconds(5))
          .build();

  /** The most one plain request may take; generous, since a request takes milliseconds. */
  static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

  final JsonMapper json = JsonMapper.builder().build();

  @BeforeEach
  void resetStubs() {
    STUB.reset();
    PROVIDER_STUB.reset();
  }

  /** One received SSE event. */
  record Event(String id, String name, JsonNode data, Instant receivedAt) {}

  /** The full stream of one session, from page-load replay to the terminal event. */
  record Followed(String sessionId, List<Event> events) {
    List<Integer> moveSeqs() {
      return events.stream()
          .filter(e -> e.name().equals("move"))
          .map(e -> e.data().get("seq").asInt())
          .toList();
    }

    Event terminal() {
      return events.getLast();
    }
  }

  /** Creates a session, opens its stream, starts it, and returns the stream once it ends. */
  Followed play(String x, String o, Duration within) throws Exception {
    String id = create(x, o);
    BlockingQueue<Event> queue = open(id);
    assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);
    return collect(id, queue, within);
  }

  /** Like {@link #play}, for a create body with language models. */
  Followed playWith(String body, Duration within) throws Exception {
    String id = createWith(body);
    BlockingQueue<Event> queue = open(id);
    assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);
    return collect(id, queue, within);
  }

  String createWith(String body) throws Exception {
    HttpResponse<String> created = post("/api/v1/sessions", body);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json.readTree(created.body()).get("id").asString();
  }

  /** X asks test/model-a; O plays random. */
  static final String MODEL_VS_RANDOM =
      "{\"strategyX\":\"model\",\"languageModelX\":\"test/model-a\",\"strategyO\":\"random\"}";

  /** X asks test/model-a, O asks test/model-b. */
  static final String MODEL_VS_MODEL =
      "{\"strategyX\":\"model\",\"languageModelX\":\"test/model-a\","
          + "\"strategyO\":\"model\",\"languageModelO\":\"test/model-b\"}";

  static List<Event> moves(Followed followed) {
    return followed.events().stream().filter(e -> e.name().equals("move")).toList();
  }

  String create(String x, String o) throws Exception {
    HttpResponse<String> created =
        post("/api/v1/sessions", "{\"strategyX\":\"%s\",\"strategyO\":\"%s\"}".formatted(x, o));
    assertThat(created.statusCode()).isEqualTo(201);
    return json.readTree(created.body()).get("id").asString();
  }

  BlockingQueue<Event> open(String sessionId) throws Exception {
    return open(sessionId, null);
  }

  /** Opens the stream as a reconnecting browser does, after {@code lastEventId} (or from 0). */
  BlockingQueue<Event> open(String sessionId, String lastEventId) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(uri("/api/v1/sessions/" + sessionId + "/events"))
            .header("Accept", "text/event-stream");
    if (lastEventId != null) {
      builder.header("Last-Event-ID", lastEventId);
    }
    HttpRequest request = builder.build();
    HttpResponse<Stream<String>> response = http.send(request, HttpResponse.BodyHandlers.ofLines());
    assertThat(response.statusCode()).isEqualTo(200);
    BlockingQueue<Event> queue = new LinkedBlockingQueue<>();
    Thread.ofVirtual()
        .start(() -> {
          String[] f = new String[3];
          response
              .body()
              .forEach(line -> {
                if (line.isEmpty()) {
                  if (f[1] != null) {
                    queue.add(new Event(f[0], f[1], json.readTree(f[2]), Instant.now()));
                  }
                  f[0] = f[1] = f[2] = null;
                } else if (!line.startsWith(":")) {
                  int colon = line.indexOf(':');
                  String value = line.substring(colon + 1).stripLeading();
                  switch (line.substring(0, colon)) {
                    case "id" -> f[0] = value;
                    case "event" -> f[1] = value;
                    case "data" -> f[2] = value;
                    default -> {}
                  }
                }
              });
        });
    return queue;
  }

  static Followed collect(String sessionId, BlockingQueue<Event> queue, Duration within)
      throws InterruptedException {
    List<Event> events = new ArrayList<>();
    long deadline = System.nanoTime() + within.toNanos();
    while (true) {
      Event e = queue.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
      if (e == null) {
        throw new AssertionError("no terminal event within " + within + "; got " + events);
      }
      events.add(e);
      if (e.name().equals("finished") || e.name().equals("errored")) {
        return new Followed(sessionId, events);
      }
    }
  }

  JsonNode details(String sessionId) throws Exception {
    return json.readTree(get("/api/v1/sessions/" + sessionId).body());
  }

  /**
   * The confirmed moves in the details equal the streamed move events: none for an unconfirmed seq.
   */
  void assertOnlyConfirmedMovesWereStreamed(Followed followed) throws Exception {
    JsonNode moves = details(followed.sessionId()).get("moves");
    List<Integer> recorded = new ArrayList<>();
    moves.forEach(m -> recorded.add(m.get("seq").asInt()));
    assertThat(followed.moveSeqs()).isEqualTo(recorded);
    for (int i = 0; i < recorded.size(); i++) {
      assertThat(recorded.get(i)).isEqualTo(i + 1);
    }
  }

  /** The origin of a move chosen by a random or rule-based strategy, on the wire. */
  static final String STRATEGY_ORIGIN =
      "{\"kind\":\"STRATEGY\",\"attempts\":null,\"thinkingTimeMs\":null,\"fallbackReason\":null}";

  /**
   * Every move whose seq matches {@code bySeq}, streamed and in the details, carries origin
   * STRATEGY; at least one move matched.
   */
  void assertStrategyOrigins(Followed followed, IntPredicate bySeq) throws Exception {
    JsonNode expected = json.readTree(STRATEGY_ORIGIN);
    List<JsonNode> streamed =
        moves(followed).stream()
            .map(Event::data)
            .filter(m -> bySeq.test(m.get("seq").asInt()))
            .toList();
    List<JsonNode> recorded = new ArrayList<>();
    details(followed.sessionId())
        .get("moves")
        .forEach(m -> {
          if (bySeq.test(m.get("seq").asInt())) {
            recorded.add(m);
          }
        });
    assertThat(streamed).isNotEmpty().hasSameSizeAs(recorded);
    assertThat(streamed)
        .allSatisfy(
            m -> assertThat(m.get("origin")).as("seq %s", m.get("seq")).isEqualTo(expected));
    assertThat(recorded)
        .allSatisfy(
            m -> assertThat(m.get("origin")).as("seq %s", m.get("seq")).isEqualTo(expected));
  }

  HttpResponse<String> get(String path) throws Exception {
    return http.send(
        HttpRequest.newBuilder(uri(path)).timeout(REQUEST_TIMEOUT).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  HttpResponse<String> post(String path, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).timeout(REQUEST_TIMEOUT);
    if (body == null) {
      request.POST(HttpRequest.BodyPublishers.noBody());
    } else {
      request
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(body));
    }
    return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
