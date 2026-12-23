package com.tictactoe.session.slice;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * A WireMock extension playing the model provider's {@code POST /v1/chat/completions} on loopback
 * (ADR-0007). Replies are scripted in order; with no script left it answers the first empty cell
 * named on the prompt's {@code Empty cells:} line, like a model that always plays legally. Every
 * request is journaled. Error replies carry provider-style text that must never reach an output.
 */
final class StubProvider implements ResponseDefinitionTransformerV2 {

  static final String NAME = "stub-provider";
  static final String PATH = "/v1/chat/completions";

  /** Provider-style text in every error body; it must never appear in any output (AC-16). */
  static final String PROVIDER_TEXT = "PROVIDER-SAYS-quota-exceeded-for-org";

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Pattern EMPTY_CELLS = Pattern.compile("Empty cells: ([0-9, ]+)");

  /** One recorded request: its body, its Authorization header and when it arrived. */
  record Request(JsonNode body, String authorization, Instant at) {
    String model() {
      return body.get("model").asString();
    }

    /** The last message's text: the prompt the provider was asked. */
    String prompt() {
      JsonNode messages = body.get("messages");
      return messages.get(messages.size() - 1).get("content").asString();
    }
  }

  private sealed interface Reply {}

  private record Answer(String content) implements Reply {}

  private record Status(int code) implements Reply {}

  private record Raw(String body) implements Reply {}

  private record ConnectionFault() implements Reply {}

  private final Queue<Reply> script = new ConcurrentLinkedQueue<>();
  private final List<Request> requests = new CopyOnWriteArrayList<>();
  private volatile Duration delay = Duration.ZERO;

  void reset() {
    script.clear();
    requests.clear();
    delay = Duration.ZERO;
  }

  /** The next replies: 200 chat completions with these message contents, in order. */
  StubProvider answers(String... contents) {
    for (String content : contents) {
      script.add(new Answer(content));
    }
    return this;
  }

  /** The next reply: this HTTP status with a provider-style error body. */
  StubProvider status(int code) {
    script.add(new Status(code));
    return this;
  }

  /** The next reply: a 200 whose body is exactly {@code body} (for malformed completions). */
  StubProvider raw(String body) {
    script.add(new Raw(body));
    return this;
  }

  /** The next reply: the connection is reset. */
  StubProvider fault() {
    script.add(new ConnectionFault());
    return this;
  }

  /** Every reply from now on is delayed by {@code delay}. */
  StubProvider delay(Duration delay) {
    this.delay = delay;
    return this;
  }

  List<Request> requests() {
    return List.copyOf(requests);
  }

  @Override
  public String getName() {
    return NAME;
  }

  @Override
  public boolean applyGlobally() {
    return false;
  }

  @Override
  public ResponseDefinition transform(ServeEvent event) {
    JsonNode body = JSON.readTree(event.getRequest().getBodyAsString());
    Request request =
        new Request(body, event.getRequest().getHeader("Authorization"), Instant.now());
    requests.add(request);
    Reply reply = script.poll();
    if (reply == null) {
      reply = new Answer("{\"cell\": " + firstEmptyCell(request.prompt()) + "}");
    }
    ResponseDefinitionBuilder response = ResponseDefinitionBuilder.responseDefinition();
    if (!delay.isZero()) {
      response.withFixedDelay((int) delay.toMillis());
    }
    return switch (reply) {
      case Answer(String content) ->
          response
              .withStatus(200)
              .withHeader("Content-Type", "application/json")
              .withBody(completion(content))
              .build();
      case Status(int code) ->
          response
              .withStatus(code)
              .withHeader("Content-Type", "application/json")
              .withBody(errorBody())
              .build();
      case Raw(String raw) ->
          response
              .withStatus(200)
              .withHeader("Content-Type", "application/json")
              .withBody(raw)
              .build();
      case ConnectionFault fault -> response.withFault(Fault.CONNECTION_RESET_BY_PEER).build();
    };
  }

  private static int firstEmptyCell(String prompt) {
    Matcher m = EMPTY_CELLS.matcher(prompt);
    if (!m.find()) {
      throw new IllegalStateException("the prompt names no empty cells");
    }
    return Integer.parseInt(m.group(1).split(",")[0].strip());
  }

  private static String completion(String content) {
    ObjectNode root = JSON.createObjectNode();
    root.put("id", "stub-completion");
    root.put("object", "chat.completion");
    ObjectNode message = root.putArray("choices").addObject().put("index", 0).putObject("message");
    message.put("role", "assistant");
    message.put("content", content);
    return JSON.writeValueAsString(root);
  }

  private static String errorBody() {
    ObjectNode root = JSON.createObjectNode();
    root.putObject("error")
        .put("message", PROVIDER_TEXT)
        .put("type", "invalid_request_error")
        .put("code", "stub_error");
    return JSON.writeValueAsString(root);
  }
}
