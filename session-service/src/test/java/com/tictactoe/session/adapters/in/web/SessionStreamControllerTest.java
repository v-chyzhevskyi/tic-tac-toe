package com.tictactoe.session.adapters.in.web;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.tictactoe.session.app.SessionFeed;
import com.tictactoe.session.app.SessionRepository;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.MoveOriginFixtures;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionFixtures;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "simulation.heartbeat=300ms")
class SessionStreamControllerTest {

  /** X O X / X O O / O X X — a draw. */
  static final int[][] DRAW = {
    {0, 0}, {0, 1}, {0, 2}, {1, 1}, {1, 0}, {1, 2}, {2, 1}, {2, 0}, {2, 2}
  };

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
  @Autowired SessionFeed feed;

  private final HttpClient http = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();

  /** One SSE frame: its fields, or a comment. */
  record Frame(String id, String event, String data, String comment) {}

  @Test
  void anUnknownSessionIsTheShared404AndNoStreamOpens() throws Exception {
    HttpResponse<String> details = get("/api/v1/sessions/" + UUID.randomUUID(), "application/json");
    for (String id : List.of(UUID.randomUUID().toString(), "not-a-uuid")) {
      HttpResponse<String> response =
          get("/api/v1/sessions/" + id + "/events", "text/event-stream");

      assertThat(response.statusCode()).isEqualTo(404);
      assertThat(response.headers().firstValue("Content-Type"))
          .hasValueSatisfying(ct -> assertThat(ct).startsWith("application/problem+json"));
      assertThat(response.body()).isEqualTo(details.body());
    }
  }

  @Test
  void aFinishedSessionReplaysEveryMoveThenFinishedAndCompletes() throws Exception {
    UUID id = running();
    for (int i = 0; i < 9; i++) {
      publishNext(id);
    }

    List<Frame> frames = readUntilClosed(id, null);

    assertThat(moveIds(frames)).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9");
    Frame first = frames.getFirst();
    assertThat(first.event()).isEqualTo("move");
    JsonNode move = json.readTree(first.data());
    assertThat(move.get("seq").asInt()).isEqualTo(1);
    assertThat(move.get("player").asString()).isEqualTo("X");
    assertThat(move.get("cell").get("row").asInt()).isZero();
    assertThat(move.get("gameStatus").asString()).isEqualTo("IN_PROGRESS");
    assertThat(move.get("confirmedAt").asString()).endsWith("Z");
    Frame last = frames.getLast();
    assertThat(last.event()).isEqualTo("finished");
    assertThat(last.id()).isNull();
    JsonNode finished = json.readTree(last.data());
    assertThat(finished.get("gameStatus").asString()).isEqualTo("DRAW");
    assertThat(finished.get("winner").isNull()).isTrue();
    assertThat(finished.get("winningLine").isNull()).isTrue();
  }

  @Test
  void anErroredSessionReplaysItsMovesThenTheSameReasonAndCompletes() throws Exception {
    UUID id = running();
    publishNext(id);
    publishNext(id);
    ErrorReason reason =
        ErrorReason.ruleRefused(
            "urn:tictactoe:problem:cell-occupied", "That cell is already taken.");
    feed.publishEnd(id, () -> sessions.update(id, s -> s.error(reason, Instant.now())));

    for (int attempt = 0; attempt < 2; attempt++) {
      List<Frame> frames = readUntilClosed(id, null);

      assertThat(moveIds(frames)).containsExactly("1", "2");
      Frame last = frames.getLast();
      assertThat(last.event()).isEqualTo("errored");
      JsonNode errored = json.readTree(last.data());
      assertThat(errored.get("kind").asString()).isEqualTo("RULE_REFUSED");
      assertThat(errored.get("message").asString()).isEqualTo("That cell is already taken.");
      assertThat(errored.get("rule").asString()).isEqualTo("urn:tictactoe:problem:cell-occupied");
    }
  }

  @Test
  void lastEventIdReplaysOnlyTheMissingMovesThenContinuesLive() throws Exception {
    UUID id = running();
    for (int i = 0; i < 5; i++) {
      publishNext(id);
    }
    BlockingQueue<Frame> frames = open(id, "3");

    assertThat(nextEvent(frames).id()).isEqualTo("4");
    assertThat(nextEvent(frames).id()).isEqualTo("5");
    publishNext(id);
    assertThat(nextEvent(frames).id()).isEqualTo("6");
    publishNext(id);
    publishNext(id);
    publishNext(id);
    assertThat(nextEvent(frames).id()).isEqualTo("7");
    assertThat(nextEvent(frames).id()).isEqualTo("8");
    assertThat(nextEvent(frames).id()).isEqualTo("9");
    assertThat(nextEvent(frames).event()).isEqualTo("finished");
  }

  @Test
  void anUnparseableLastEventIdReplaysEverything() throws Exception {
    // Not pinned upstream: treated as absent; the page dedupes by seq.
    UUID id = running();
    publishNext(id);
    publishNext(id);
    BlockingQueue<Frame> frames = open(id, "abc");

    assertThat(nextEvent(frames).id()).isEqualTo("1");
    assertThat(nextEvent(frames).id()).isEqualTo("2");
  }

  @Test
  void anIdleStreamGetsAHeartbeatComment() throws Exception {
    UUID id = running();
    BlockingQueue<Frame> frames = open(id, null);

    Frame opening = next(frames); // sent at once, so the stream opens without waiting
    Frame periodic = next(frames); // then one per heartbeat period (300 ms here)

    assertThat(opening.comment()).isEqualTo("keep-alive");
    assertThat(periodic.comment()).isEqualTo("keep-alive");
  }

  @Test
  void eachOriginKindIsOnTheWireIdenticallyLiveReplayedAndInTheDetails() throws Exception {
    UUID id =
        running(
            SessionFixtures.createdWithModels(
                SessionFixtures.MODEL, SessionFixtures.MODEL_A, SessionFixtures.RANDOM, null));
    BlockingQueue<Frame> live = open(id, null);
    publishNext(id, MoveOrigin.model(2, Duration.ofNanos(1_840_900_000)));
    publishNext(id, MoveOrigin.strategy());
    publishNext(id, MoveOriginFixtures.worstCase());
    List<String> liveData =
        List.of(nextEvent(live).data(), nextEvent(live).data(), nextEvent(live).data());

    BlockingQueue<Frame> replay = open(id, null);
    List<String> replayData =
        List.of(nextEvent(replay).data(), nextEvent(replay).data(), nextEvent(replay).data());

    assertThat(replayData).isEqualTo(liveData);
    assertThat(json.readTree(liveData.get(0)).get("origin"))
        .isEqualTo(
            json.readTree(
                "{\"kind\":\"MODEL\",\"attempts\":2,\"thinkingTimeMs\":1840,\"fallbackReason\":null}"));
    assertThat(json.readTree(liveData.get(1)).get("origin"))
        .isEqualTo(
            json.readTree(
                "{\"kind\":\"STRATEGY\",\"attempts\":null,\"thinkingTimeMs\":null,\"fallbackReason\":null}"));
    assertThat(json.readTree(liveData.get(2)).get("origin"))
        .isEqualTo(
            json.readTree(
                "{\"kind\":\"FALLBACK\",\"attempts\":3,\"thinkingTimeMs\":10000,"
                    + "\"fallbackReason\":\"NO_ANSWER_IN_TIME\"}"));

    JsonNode details = json.readTree(get("/api/v1/sessions/" + id, "application/json").body());
    for (int i = 0; i < 3; i++) {
      assertThat(details.get("moves").get(i).get("origin"))
          .isEqualTo(json.readTree(liveData.get(i)).get("origin"));
    }
    assertThat(details.get("languageModelX").asString()).isEqualTo("test/model-a");
    assertThat(details.get("languageModelO").isNull()).isTrue();
    assertThat(details.get("startedAt").asString()).endsWith("Z");
    assertThat(details.get("endedAt").isNull()).isTrue();
  }

  @Test
  void aProviderErroredReasonNamesItsKindWithNoRule() throws Exception {
    UUID id =
        running(
            SessionFixtures.createdWithModels(
                SessionFixtures.MODEL, SessionFixtures.MODEL_A, SessionFixtures.RANDOM, null));
    publishNext(id, MoveOrigin.model(1, Duration.ofMillis(900)));
    feed.publishEnd(
        id,
        () -> sessions.update(id, s -> s.error(ErrorReason.providerKeyRefused(), Instant.now())));

    List<Frame> frames = readUntilClosed(id, null);

    JsonNode errored = json.readTree(frames.getLast().data());
    assertThat(frames.getLast().event()).isEqualTo("errored");
    assertThat(errored.get("kind").asString()).isEqualTo("PROVIDER_KEY_REFUSED");
    assertThat(errored.get("message").asString()).isEqualTo("The model provider refused the key.");
    assertThat(errored.has("rule")).isTrue();
    assertThat(errored.get("rule").isNull()).isTrue();
    JsonNode details = json.readTree(get("/api/v1/sessions/" + id, "application/json").body());
    assertThat(details.get("error")).isEqualTo(errored);
    assertThat(details.get("endedAt").asString()).endsWith("Z");
  }

  // --- helpers -------------------------------------------------------------------------------

  /** A session moved to RUNNING with a game id, without launching the background loop. */
  private UUID running() {
    return running(
        Session.create(
            UUID.randomUUID(),
            SessionFixtures.RANDOM,
            null,
            SessionFixtures.RANDOM,
            null,
            Instant.now()));
  }

  private UUID running(Session created) {
    sessions.create(created, Integer.MAX_VALUE, Integer.MAX_VALUE);
    sessions.update(created.id(), s -> s.start(Instant.now()).attachGame(UUID.randomUUID()));
    return created.id();
  }

  private void publishNext(UUID id) {
    publishNext(id, MoveOrigin.strategy());
  }

  private void publishNext(UUID id, MoveOrigin origin) {
    feed.publishMove(
        id,
        () ->
            sessions.update(
                id,
                s -> {
                  int seq = s.confirmedMoves().size() + 1;
                  var c =
                      SessionFixtures.confirmation(
                          s.lastBoard(), seq, DRAW[seq - 1][0], DRAW[seq - 1][1]);
                  if (seq == 9) {
                    c =
                        new com.tictactoe.session.domain.Confirmation(
                            9, c.player(), c.cell(), c.board(), GameStatus.DRAW, null, null);
                  }
                  return s.record(c, origin, Instant.now());
                }));
  }

  private static List<String> moveIds(List<Frame> frames) {
    return frames.stream().filter(f -> "move".equals(f.event())).map(Frame::id).toList();
  }

  private List<Frame> readUntilClosed(UUID id, String lastEventId) throws Exception {
    HttpResponse<Stream<String>> response = stream(id, lastEventId);
    assertThat(response.statusCode()).isEqualTo(200);
    List<Frame> frames = new ArrayList<>();
    parse(response.body(), frames::add);
    return frames.stream().filter(f -> f.comment() == null).toList();
  }

  private BlockingQueue<Frame> open(UUID id, String lastEventId) throws Exception {
    HttpResponse<Stream<String>> response = stream(id, lastEventId);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(ct -> assertThat(ct).startsWith("text/event-stream"));
    BlockingQueue<Frame> queue = new LinkedBlockingQueue<>();
    Thread.ofVirtual().start(() -> parse(response.body(), queue::add));
    return queue;
  }

  private static Frame next(BlockingQueue<Frame> frames) throws InterruptedException {
    Frame frame = frames.poll(5, TimeUnit.SECONDS);
    assertThat(frame).as("an SSE frame within 5 s").isNotNull();
    return frame;
  }

  private static Frame nextEvent(BlockingQueue<Frame> frames) throws InterruptedException {
    Frame frame;
    do {
      frame = next(frames);
    } while (frame.comment() != null);
    return frame;
  }

  private static void parse(Stream<String> lines, java.util.function.Consumer<Frame> sink) {
    String[] f = new String[4];
    lines.forEach(line -> {
      if (line.isEmpty()) {
        if (f[0] != null || f[1] != null || f[2] != null || f[3] != null) {
          sink.accept(new Frame(f[0], f[1], f[2], f[3]));
        }
        java.util.Arrays.fill(f, null);
      } else if (line.startsWith(":")) {
        f[3] = line.substring(1).strip();
      } else {
        int colon = line.indexOf(':');
        String field = line.substring(0, colon);
        String value = line.substring(colon + 1).stripLeading();
        switch (field) {
          case "id" -> f[0] = value;
          case "event" -> f[1] = value;
          case "data" -> f[2] = f[2] == null ? value : f[2] + "\n" + value;
          default -> {}
        }
      }
    });
  }

  private HttpResponse<Stream<String>> stream(UUID id, String lastEventId) throws Exception {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(uri("/api/v1/sessions/" + id + "/events"))
            .header("Accept", "text/event-stream")
            .timeout(Duration.ofSeconds(20));
    if (lastEventId != null) {
      request.header("Last-Event-ID", lastEventId);
    }
    return http.send(request.build(), HttpResponse.BodyHandlers.ofLines());
  }

  private HttpResponse<String> get(String path, String accept) throws Exception {
    return http.send(
        HttpRequest.newBuilder(uri(path)).header("Accept", accept).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
