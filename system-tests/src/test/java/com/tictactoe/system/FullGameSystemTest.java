package com.tictactoe.system;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Full automated games across both real services at the default pace: every confirmed move is
 * streamed live and in order, each game ends in a result in time, and the session's view of each
 * game equals the engine's.
 */
class FullGameSystemTest {

  private static final Duration BOOT_TIMEOUT = Duration.ofSeconds(60);
  private static final Duration GAME_LIMIT = Duration.ofSeconds(15);
  private static final Duration FIRST_MOVE_LIMIT = Duration.ofSeconds(2);
  private static final Duration LIVE_DELAY_P95 = Duration.ofMillis(500);
  private static final HttpClient HTTP = HttpClient.newHttpClient();

  private static ServiceProcess engine;
  private static ServiceProcess session;

  @BeforeAll
  static void startServices() throws Exception {
    engine = ServiceProcess.start("engine", "engine.jar", Map.of());
    engine.awaitHealthy(BOOT_TIMEOUT);
    session =
        ServiceProcess.start("session", "session.jar", Map.of("ENGINE_BASE_URL", engine.baseUrl()));
    session.awaitHealthy(BOOT_TIMEOUT);
  }

  @AfterAll
  static void stopServices() throws Exception {
    if (session != null) {
      session.close();
    }
    if (engine != null) {
      engine.close();
    }
  }

  record Event(String id, String name, String data, Instant receivedAt) {}

  record Played(
      String sessionId, String strategyX, String strategyO, Instant startedAt, List<Event> events) {
    List<Event> moves() {
      return events.stream().filter(e -> e.name().equals("move")).toList();
    }

    Event terminal() {
      return events.getLast();
    }
  }

  @Test
  void severalGamesPlayToAResultLiveInOrderAndInAgreementWithTheEngine() throws Exception {
    List<String[]> pairs =
        List.of(
            new String[] {"rule-based", "random"},
            new String[] {"rule-based", "random"},
            new String[] {"random", "rule-based"},
            new String[] {"rule-based", "rule-based"});
    List<Played> games = new ArrayList<>();
    try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<Played>> futures = new ArrayList<>();
      for (String[] pair : pairs) {
        futures.add(pool.submit(() -> play(pair[0], pair[1])));
      }
      for (Future<Played> future : futures) {
        games.add(future.get(40, TimeUnit.SECONDS));
      }
    }

    List<Long> liveDelaysMs = new ArrayList<>();
    for (Played game : games) {
      String label = game.strategyX() + " vs " + game.strategyO() + " (" + game.sessionId() + ")";
      List<Event> moves = game.moves();

      // AC-05: moves 1..N, no gap or duplicate, then one result event.
      List<Integer> seqs = moves.stream().map(e -> Integer.parseInt(e.id())).toList();
      assertThat(seqs).as(label).isNotEmpty();
      for (int i = 0; i < seqs.size(); i++) {
        assertThat(seqs.get(i)).as(label + " move numbers").isEqualTo(i + 1);
      }
      Event finished = game.terminal();
      assertThat(finished.name()).as(label + " terminal event").isEqualTo("finished");
      String status = field(finished.data(), "gameStatus");
      assertThat(status).as(label).isIn("WON", "DRAW");
      if (status.equals("WON")) {
        assertThat(field(finished.data(), "winner")).as(label).isIn("X", "O");
        assertThat(finished.data()).as(label).containsPattern("\"winningLine\":\\[\\{");
      }
      if (game.strategyX().equals("rule-based") && game.strategyO().equals("rule-based")) {
        assertThat(status).as(label + ": two perfect players draw (SAD §11)").isEqualTo("DRAW");
      }

      // AC-01 / AC-05 timing at the default pace.
      assertThat(Duration.between(game.startedAt(), moves.getFirst().receivedAt()))
          .as(label + " first move")
          .isLessThanOrEqualTo(FIRST_MOVE_LIMIT);
      assertThat(Duration.between(game.startedAt(), finished.receivedAt()))
          .as(label + " whole game")
          .isLessThanOrEqualTo(GAME_LIMIT);

      // Live delay: session confirmation → delivered to a following viewer.
      for (Event move : moves) {
        Instant confirmedAt = Instant.parse(field(move.data(), "confirmedAt"));
        liveDelaysMs.add(Duration.between(confirmedAt, move.receivedAt()).toMillis());
      }

      // AC-12 / AC-15: the session's details equal the engine's game view.
      String details = session.get("/api/v1/sessions/" + game.sessionId()).body();
      assertThat(field(details, "state")).as(label).isEqualTo("FINISHED");
      assertThat(arrayOf(details, "moves")).as(label).contains("\"seq\":" + seqs.size());
      String gameId = field(details, "gameId");
      HttpResponse<String> engineView = engine.get("/api/v1/games/" + gameId);
      assertThat(engineView.statusCode()).as(label).isEqualTo(200);
      assertThat(arrayOf(details, "board"))
          .as(label + " board")
          .isEqualTo(arrayOf(engineView.body(), "board"));
      assertThat(field(details, "gameStatus"))
          .as(label)
          .isEqualTo(field(engineView.body(), "status"));
      assertThat(field(details, "winner")).as(label).isEqualTo(field(engineView.body(), "winner"));
      assertThat(arrayOf(details, "winningLine"))
          .as(label)
          .isEqualTo(arrayOf(engineView.body(), "winningLine"));
    }

    List<Long> sorted = liveDelaysMs.stream().sorted().toList();
    long p95 = sorted.get((int) Math.ceil(sorted.size() * 0.95) - 1);
    assertThat(sorted).as("live delay samples").hasSizeGreaterThanOrEqualTo(20);
    assertThat(p95)
        .as("live delay p95 (ms) over " + sorted.size() + " moves")
        .isLessThanOrEqualTo(LIVE_DELAY_P95.toMillis());
  }

  /** The assignment's own endpoints, exactly as it writes them, from create to a result. */
  @Test
  void theAssignmentsEndpointsPlayAFullGame() throws Exception {
    HttpResponse<String> created = post("/sessions", null);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = field(created.body(), "id");
    BlockingQueue<Event> queue = follow(id);
    assertThat(post("/sessions/" + id + "/simulate", null).statusCode()).isEqualTo(202);
    Event event;
    do {
      event = queue.poll(30, TimeUnit.SECONDS);
      assertThat(event).as("an SSE event of " + id + " within 30 s").isNotNull();
    } while (event.name().equals("move"));

    assertThat(event.name()).isEqualTo("finished");
    String details = session.get("/sessions/" + id).body();
    HttpResponse<String> game = engine.get("/games/" + field(details, "gameId"));
    assertThat(game.statusCode()).isEqualTo(200);
    assertThat(field(details, "gameStatus"))
        .isIn("WON", "DRAW")
        .isEqualTo(field(game.body(), "status"));
    assertThat(arrayOf(details, "board")).isEqualTo(arrayOf(game.body(), "board"));
  }

  /** No key reaches the child process: the model strategy is unavailable (AC-13, AC-18). */
  @Test
  void withoutAKeyTheModelStrategyIsReportedUnavailable() throws Exception {
    String strategies = session.get("/api/v1/strategies").body();

    assertThat(strategies).contains("\"strategies\":[\"random\",\"rule-based\"]");
    assertThat(strategies).contains("\"available\":false");
    assertThat(strategies).contains("No model provider key is configured.");
  }

  /** Creates a session, follows its stream, starts it, and returns once the stream ends. */
  private static Played play(String x, String o) throws Exception {
    HttpResponse<String> created =
        post("/api/v1/sessions", "{\"strategyX\":\"%s\",\"strategyO\":\"%s\"}".formatted(x, o));
    assertThat(created.statusCode()).isEqualTo(201);
    String id = field(created.body(), "id");
    BlockingQueue<Event> queue = follow(id);
    Instant startedAt = Instant.now();
    assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);
    List<Event> events = new ArrayList<>();
    while (true) {
      Event event = queue.poll(30, TimeUnit.SECONDS);
      assertThat(event).as("an SSE event of " + id + " within 30 s; so far " + events).isNotNull();
      events.add(event);
      if (event.name().equals("finished") || event.name().equals("errored")) {
        return new Played(id, x, o, startedAt, events);
      }
    }
  }

  private static BlockingQueue<Event> follow(String sessionId) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(
                URI.create(session.baseUrl() + "/api/v1/sessions/" + sessionId + "/events"))
            .header("Accept", "text/event-stream")
            .build();
    HttpResponse<Stream<String>> response =
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofLines()).get(5, TimeUnit.SECONDS);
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
                    queue.add(new Event(f[0], f[1], f[2], Instant.now()));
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

  private static HttpResponse<String> post(String path, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(session.baseUrl() + path));
    if (body == null) {
      request.POST(HttpRequest.BodyPublishers.noBody());
    } else {
      request
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(body));
    }
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  /**
   * A top-level scalar field of a flat JSON object ("null" for JSON null). No JSON library here.
   */
  private static String field(String json, String name) {
    Matcher m =
        Pattern.compile("\"" + Pattern.quote(name) + "\":(\"([^\"]*)\"|null|-?[0-9.]+|true|false)")
            .matcher(json);
    assertThat(m.find()).as("field " + name + " in " + json).isTrue();
    return m.group(2) != null ? m.group(2) : m.group(1);
  }

  /** The raw text of a top-level array field, or "null". */
  private static String arrayOf(String json, String name) {
    int start = json.indexOf("\"" + name + "\":");
    assertThat(start).as("field " + name + " in " + json).isNotNegative();
    int i = start + name.length() + 3;
    if (json.startsWith("null", i)) {
      return "null";
    }
    int depth = 0;
    for (int j = i; j < json.length(); j++) {
      char c = json.charAt(j);
      if (c == '[') {
        depth++;
      } else if (c == ']' && --depth == 0) {
        return json.substring(i, j + 1);
      }
    }
    throw new AssertionError("unterminated array " + name + " in " + json);
  }
}
