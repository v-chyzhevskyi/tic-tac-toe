package com.tictactoe.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A model against model game across both real services, with a stub model provider on loopback:
 * each player asks only its own language model, and every move is the model's (AC-02).
 */
class ModelGameSystemTest {

  private static final Duration BOOT_TIMEOUT = Duration.ofSeconds(60);
  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final Pattern MODEL = Pattern.compile("\"model\"\\s*:\\s*\"([^\"]+)\"");
  private static final Pattern PLAYER = Pattern.compile("You are ([XO])\\.");
  private static final Pattern EMPTY = Pattern.compile("Empty cells: ([0-9, ]+)");

  /** A sentinel, not a key: letters that never occur in UUIDs or log text. */
  private static final String KEY = "QZXJVKWQZXJVKWQZXJVKWQZX";

  record Asked(String model, String player, String authorization) {}

  private static final List<Asked> ASKED = new CopyOnWriteArrayList<>();
  private static HttpServer provider;
  private static ServiceProcess engine;
  private static ServiceProcess session;

  @BeforeAll
  static void startServices() throws Exception {
    provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    provider.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    provider.createContext("/v1/chat/completions", ModelGameSystemTest::answer);
    provider.start();
    engine = ServiceProcess.start("engine", "engine.jar", Map.of());
    engine.awaitHealthy(BOOT_TIMEOUT);
    session =
        ServiceProcess.start(
            "session",
            "session.jar",
            Map.of("ENGINE_BASE_URL", engine.baseUrl()),
            Map.of(
                "model.api-key",
                KEY,
                "model.base-url",
                "http://127.0.0.1:" + provider.getAddress().getPort(),
                "model.offered",
                "test/model-a,test/model-b",
                "model.default",
                "test/model-a"));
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
    if (provider != null) {
      provider.stop(0);
    }
  }

  /** Answers the first empty cell the prompt names, as a chat completion. */
  private static void answer(HttpExchange exchange) throws IOException {
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    ASKED.add(
        new Asked(
            group(MODEL, body),
            group(PLAYER, body),
            exchange.getRequestHeaders().getFirst("Authorization")));
    String cell = group(EMPTY, body).split(",")[0].strip();
    byte[] reply =
        ("{\"id\":\"stub\",\"object\":\"chat.completion\",\"choices\":[{\"index\":0,"
                + "\"message\":{\"role\":\"assistant\",\"content\":\"{\\\"cell\\\": "
                + cell
                + "}\"}}]}")
            .getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(200, reply.length);
    exchange.getResponseBody().write(reply);
    exchange.close();
  }

  private static String group(Pattern pattern, String text) {
    Matcher m = pattern.matcher(text);
    return m.find() ? m.group(1) : "?";
  }

  @Test
  void modelAgainstModelFinishesWithEveryMoveTheModelsAndEachPlayerAskingItsOwnModel()
      throws Exception {
    assertThat(session.get("/api/v1/strategies").body()).contains("\"available\":true");
    HttpResponse<String> created =
        post(
            "/api/v1/sessions",
            "{\"strategyX\":\"model\",\"languageModelX\":\"test/model-a\","
                + "\"strategyO\":\"model\",\"languageModelO\":\"test/model-b\"}");
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    String id = field(created.body(), "id");
    Stream<String> stream = follow(id);
    assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);

    List<String> events = readUntilTerminal(stream);

    assertThat(events.getLast()).startsWith("finished ");
    List<String> moves = events.stream().filter(e -> e.startsWith("move ")).toList();
    assertThat(moves).isNotEmpty();
    assertThat(moves).allMatch(m -> m.contains("\"kind\":\"MODEL\""), "every origin is MODEL");
    assertThat(ASKED).hasSize(moves.size());
    assertThat(ASKED)
        .filteredOn(a -> a.player().equals("X"))
        .allMatch(a -> a.model().equals("test/model-a"));
    assertThat(ASKED)
        .filteredOn(a -> a.player().equals("O"))
        .allMatch(a -> a.model().equals("test/model-b"));
    assertThat(ASKED).allMatch(a -> ("Bearer " + KEY).equals(a.authorization()));
    String details = session.get("/api/v1/sessions/" + id).body();
    assertThat(field(details, "state")).isEqualTo("FINISHED");
    HttpResponse<String> engineView = engine.get("/api/v1/games/" + field(details, "gameId"));
    assertThat(engineView.statusCode()).isEqualTo(200);
    assertThat(arrayOf(details, "board"))
        .as("the session's board is the engine's")
        .isEqualTo(arrayOf(engineView.body(), "board"));
  }

  private static Stream<String> follow(String id) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(session.baseUrl() + "/api/v1/sessions/" + id + "/events"))
            .header("Accept", "text/event-stream")
            .build();
    HttpResponse<Stream<String>> response = HTTP.send(request, HttpResponse.BodyHandlers.ofLines());
    assertThat(response.statusCode()).isEqualTo(200);
    return response.body();
  }

  /** "name data" per event, up to and including finished or errored. */
  private static List<String> readUntilTerminal(Stream<String> lines) {
    List<String> events = new ArrayList<>();
    String[] event = new String[2];
    var it = lines.iterator();
    while (it.hasNext()) {
      String line = it.next();
      if (line.startsWith("event:")) {
        event[0] = line.substring(6).strip();
      } else if (line.startsWith("data:")) {
        event[1] = line.substring(5).strip();
      } else if (line.isEmpty() && event[0] != null) {
        events.add(event[0] + " " + event[1]);
        if (event[0].equals("finished") || event[0].equals("errored")) {
          return events;
        }
        event[0] = event[1] = null;
      }
    }
    throw new AssertionError("the stream ended without a terminal event: " + events);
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

  private static String field(String json, String name) {
    Matcher m = Pattern.compile("\"" + Pattern.quote(name) + "\":\"([^\"]*)\"").matcher(json);
    assertThat(m.find()).as("field " + name + " in " + json).isTrue();
    return m.group(1);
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
