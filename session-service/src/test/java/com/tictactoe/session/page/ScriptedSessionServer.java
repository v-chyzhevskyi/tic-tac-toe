package com.tictactoe.session.page;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Stands in for the session service in page component tests: serves the real {@code index.html},
 * canned REST answers, and SSE streams the test pushes frames into live. No engine, no Spring.
 */
final class ScriptedSessionServer implements AutoCloseable {

  static final Path PAGE = Path.of("src/main/resources/static/index.html");
  static final java.util.regex.Pattern DETAILS =
      java.util.regex.Pattern.compile("/api/v1/sessions/[^/]+");

  record Answer(int status, String contentType, String body, CountDownLatch release) {}

  record Request(String method, String path, String body, String lastEventId) {}

  /** One open SSE connection from the page. */
  static final class Stream {
    final String path;
    final String lastEventId;
    private final OutputStream out;
    private final CountDownLatch closed = new CountDownLatch(1);

    Stream(String path, String lastEventId, OutputStream out) {
      this.path = path;
      this.lastEventId = lastEventId;
      this.out = out;
    }

    synchronized Stream send(String frame) {
      try {
        out.write((frame + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
      } catch (IOException e) {
        throw new IllegalStateException("page went away", e);
      }
      return this;
    }

    Stream move(int seq, String player, int row, int col, String gameStatus) {
      return send(
          ("id: %d\nevent: move\ndata: {\"seq\":%d,\"player\":\"%s\",\"cell\":{\"row\":%d,\"col\":%d},"
                  + "\"gameStatus\":\"%s\",\"confirmedAt\":\"2026-01-01T00:00:0%dZ\"}")
              .formatted(seq, seq, player, row, col, gameStatus, seq));
    }

    /** A {@code move} with its origin, e.g. {@link PageTestBase#model(int, long)}. */
    Stream move(int seq, String player, int row, int col, String gameStatus, String origin) {
      return send(
          ("id: %d\nevent: move\ndata: {\"seq\":%d,\"player\":\"%s\",\"cell\":{\"row\":%d,\"col\":%d},"
                  + "\"gameStatus\":\"%s\",\"confirmedAt\":\"2026-01-01T00:00:0%dZ\",\"origin\":%s}")
              .formatted(seq, seq, player, row, col, gameStatus, seq, origin));
    }

    Stream errored(String kind, String message) {
      return send(
          "event: errored\ndata: {\"kind\":\"%s\",\"message\":\"%s\",\"rule\":null}"
              .formatted(kind, message));
    }

    /** Ends the response; EventSource then reconnects unless the page closed it. */
    void close() {
      closed.countDown();
    }
  }

  private final HttpServer server;
  private final Map<String, Answer> answers = new ConcurrentHashMap<>();
  private final List<Request> requests = new CopyOnWriteArrayList<>();
  private final Map<String, Integer> refusedStreams = new ConcurrentHashMap<>();
  private final BlockingQueue<Stream> streams = new LinkedBlockingQueue<>();
  private volatile CountDownLatch streamGate;

  /** New event streams wait (no response headers yet) until the returned latch is released. */
  CountDownLatch holdStreams() {
    streamGate = new CountDownLatch(1);
    return streamGate;
  }

  ScriptedSessionServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/", this::handle);
    server.start();
  }

  String url(String pathAndQuery) {
    return "http://127.0.0.1:" + server.getAddress().getPort() + pathAndQuery;
  }

  /** Answers {@code METHOD path} (exact path) with this response. */
  ScriptedSessionServer answer(String method, String path, int status, String json) {
    String type = status >= 400 ? "application/problem+json" : "application/json";
    answers.put(method + " " + path, new Answer(status, type, json, null));
    return this;
  }

  /** Like {@link #answer}, but holds the response until the returned latch is counted down. */
  CountDownLatch answerLater(String method, String path, int status, String json) {
    CountDownLatch release = new CountDownLatch(1);
    String type = status >= 400 ? "application/problem+json" : "application/json";
    answers.put(method + " " + path, new Answer(status, type, json, release));
    return release;
  }

  /** The event stream of this session answers 404 before it opens. */
  ScriptedSessionServer refuseStream(String sessionId) {
    refusedStreams.put("/api/v1/sessions/" + sessionId + "/events", 404);
    return this;
  }

  /** The next SSE connection the page opens. */
  Stream nextStream() throws InterruptedException {
    Stream stream = streams.poll(10, TimeUnit.SECONDS);
    if (stream == null) {
      throw new AssertionError("the page opened no event stream within 10 s");
    }
    return stream;
  }

  boolean noStreamWithin(long millis) throws InterruptedException {
    return streams.poll(millis, TimeUnit.MILLISECONDS) == null;
  }

  List<Request> requests() {
    return List.copyOf(requests);
  }

  List<Request> requests(String method, String pathPrefix) {
    return requests.stream()
        .filter(r -> r.method().equals(method) && r.path().startsWith(pathPrefix))
        .toList();
  }

  private void handle(HttpExchange exchange) throws IOException {
    String method = exchange.getRequestMethod();
    String path = exchange.getRequestURI().getPath();
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    String lastEventId = exchange.getRequestHeaders().getFirst("Last-Event-ID");
    requests.add(new Request(method, path, body, lastEventId));
    try {
      if (method.equals("GET") && (path.equals("/") || path.equals("/index.html"))) {
        write(exchange, 200, "text/html; charset=utf-8", Files.readString(PAGE));
      } else if (method.equals("GET") && path.endsWith("/events")) {
        stream(exchange, path, lastEventId);
      } else {
        Answer answer = answers.get(method + " " + path);
        if (answer == null && method.equals("GET") && DETAILS.matcher(path).matches()) {
          // A followed session's details, unless a test scripts them: running, no model player.
          String id = path.substring(path.lastIndexOf('/') + 1);
          write(exchange, 200, "application/json", PageTestBase.session(id, "RUNNING"));
          return;
        }
        if (answer == null) {
          write(exchange, 404, "application/problem+json", "{\"status\":404,\"code\":\"none\"}");
          return;
        }
        if (answer.release() != null) {
          answer.release().await(10, TimeUnit.SECONDS);
        }
        write(exchange, answer.status(), answer.contentType(), answer.body());
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      exchange.close();
    }
  }

  private void stream(HttpExchange exchange, String path, String lastEventId)
      throws IOException, InterruptedException {
    if (refusedStreams.containsKey(path)) {
      write(
          exchange,
          404,
          "application/problem+json",
          "{\"type\":\"urn:tictactoe:problem:session-not-found\",\"title\":\"Session not found\","
              + "\"status\":404,\"detail\":\"This session does not exist or is no longer available.\","
              + "\"code\":\"session.not_found\"}");
      return;
    }
    CountDownLatch gate = streamGate;
    if (gate != null) {
      gate.await(10, TimeUnit.SECONDS);
    }
    exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
    exchange.getResponseHeaders().set("Cache-Control", "no-cache");
    exchange.sendResponseHeaders(200, 0);
    OutputStream out = exchange.getResponseBody();
    out.write(": open\n\n".getBytes(StandardCharsets.UTF_8));
    out.flush();
    Stream stream = new Stream(path, lastEventId, out);
    streams.add(stream);
    stream.closed.await(60, TimeUnit.SECONDS);
  }

  private static void write(HttpExchange exchange, int status, String type, String body)
      throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", type);
    exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
    if (bytes.length > 0) {
      exchange.getResponseBody().write(bytes);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
