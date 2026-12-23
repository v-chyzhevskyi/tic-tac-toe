package com.tictactoe.session.adapters.out.model;

import com.tictactoe.session.adapters.out.model.ChatDtos.ChatRequest;
import com.tictactoe.session.adapters.out.model.ChatDtos.Message;
import com.tictactoe.session.app.LanguageModel;
import com.tictactoe.session.app.ModelOutcome;
import com.tictactoe.session.app.ModelPrompt;
import com.tictactoe.session.domain.LanguageModelName;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls Together AI's chat completions over {@link RestClient}, one HTTP attempt per call, and
 * classifies every result by status alone (ADR-0004). The outcome never depends on the provider's
 * error body, and the key goes only in the {@code Authorization} header (ADR-0007). At INFO and
 * WARN no request or response body is logged. At DEBUG (off by default, for diagnosing a live
 * provider) the prompt and each response body are logged, cut at {@value #MAX_LOGGED_CHARS}
 * characters, with any run of the key redacted. The read timeout is the attempt limit, a backstop
 * for a call that outlives its waiter.
 */
public class TogetherLanguageModel implements LanguageModel {

  private static final Logger log = LoggerFactory.getLogger(TogetherLanguageModel.class);
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final int MAX_TOKENS = 64;

  /**
   * A completion of {@link #MAX_TOKENS} tokens is a few hundred bytes; a 200 body larger than this
   * is untrusted output that is never buffered whole (sad §8).
   */
  static final int MAX_BODY_BYTES = 64 * 1024;

  static final int MAX_LOGGED_CHARS = 2048;

  private static final Pattern PLAIN_TOKEN = Pattern.compile("[a-z_]{1,32}");

  private final RestClient http;
  private final ApiKey key;

  public TogetherLanguageModel(
      RestClient.Builder builder,
      URI baseUrl,
      ApiKey key,
      Duration connectTimeout,
      Duration readTimeout) {
    this.key = Objects.requireNonNull(key);
    HttpClient jdk =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(connectTimeout)
            .build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
    factory.setReadTimeout(readTimeout);
    this.http = builder.clone().baseUrl(baseUrl.toString()).requestFactory(factory).build();
  }

  @Override
  public ModelOutcome ask(LanguageModelName model, ModelPrompt prompt) {
    ChatRequest body =
        new ChatRequest(
            model.value(),
            List.of(new Message("system", prompt.system()), new Message("user", prompt.user())),
            ChatDtos.CELL,
            MAX_TOKENS,
            ChatDtos.NO_REASONING);
    if (log.isDebugEnabled()) {
      log.debug(
          "Model provider request: model={}, max_tokens={}, prompt={}",
          model.value(),
          MAX_TOKENS,
          forLog(prompt.user()));
    }
    long started = System.nanoTime();
    try {
      return http.post()
          .uri("/v1/chat/completions")
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON)
          .header(HttpHeaders.AUTHORIZATION, "Bearer " + key.value())
          .body(body)
          .exchange((request, response) -> {
            int status = response.getStatusCode().value();
            if (status == 200) {
              byte[] bytes = response.getBody().readNBytes(MAX_BODY_BYTES + 1);
              logBody(status, started, bytes);
              if (bytes.length > MAX_BODY_BYTES) {
                log.warn("Model provider answered 200 with a body over {} bytes", MAX_BODY_BYTES);
                return new ModelOutcome.Unexpected();
              }
              return readCompletion(bytes);
            }
            if (log.isDebugEnabled()) {
              logBody(status, started, response.getBody().readNBytes(MAX_LOGGED_CHARS));
            }
            return byStatus(status);
          });
    } catch (RestClientException e) {
      if (Thread.currentThread().isInterrupted()) {
        // cut by its waiter at the attempt deadline or at shutdown: the waiter has moved on and
        // never reads this outcome, so it is no provider fault worth a warning
        return new ModelOutcome.Temporary(ModelOutcome.Cause.TIMED_OUT);
      }
      ModelOutcome.Cause cause =
          isTimeout(e) ? ModelOutcome.Cause.TIMED_OUT : ModelOutcome.Cause.NO_CONNECTION;
      log.warn("Model provider call failed: {}", cause);
      return new ModelOutcome.Temporary(cause);
    }
  }

  /** A chat completion's first message content is the answer; anything else is unexpected. */
  private static ModelOutcome readCompletion(byte[] bytes) {
    JsonNode root;
    try {
      root = JSON.readTree(bytes);
    } catch (JacksonException e) {
      log.warn("Model provider answered 200 with something that is not JSON");
      return new ModelOutcome.Unexpected();
    }
    JsonNode message = root == null ? null : root.path("choices").path(0).get("message");
    if (message == null || !message.isObject()) {
      log.warn("Model provider answered 200 with something that is not a chat completion");
      return new ModelOutcome.Unexpected();
    }
    JsonNode content = message.get("content");
    if (content == null
        || content.isNull()
        || (content.isString() && content.asString().isEmpty())) {
      log.warn(
          "Model provider answered 200 with empty content (finish_reason={})",
          plainToken(root.path("choices").path(0).path("finish_reason")));
      return new ModelOutcome.Answer("");
    }
    if (!content.isString()) {
      log.warn("Model provider answered 200 with a message whose content is not text");
      return new ModelOutcome.Unexpected();
    }
    return new ModelOutcome.Answer(content.asString());
  }

  private void logBody(int status, long startedNanos, byte[] body) {
    if (log.isDebugEnabled()) {
      log.debug(
          "Model provider answered {} in {} ms: {}",
          status,
          (System.nanoTime() - startedNanos) / 1_000_000,
          key.redactIn(forLog(new String(body, StandardCharsets.UTF_8))));
    }
  }

  /** One line, at most {@link #MAX_LOGGED_CHARS} characters. */
  private static String forLog(String text) {
    String line = text.replace("\r", "\\r").replace("\n", "\\n");
    return line.length() <= MAX_LOGGED_CHARS
        ? line
        : line.substring(0, MAX_LOGGED_CHARS) + "…(" + line.length() + " chars)";
  }

  /** A finish reason is logged only when it is a plain token such as {@code length}. */
  private static String plainToken(JsonNode node) {
    if (node == null || !node.isString()) {
      return "none";
    }
    String value = node.asString();
    return PLAIN_TOKEN.matcher(value).matches() ? value : "unreadable";
  }

  private static ModelOutcome byStatus(int status) {
    ModelOutcome outcome =
        switch (status) {
          case 401 -> new ModelOutcome.Permanent(ModelOutcome.Kind.KEY_REFUSED);
          case 402 -> new ModelOutcome.Permanent(ModelOutcome.Kind.CREDIT_EXHAUSTED);
          case 403, 404 -> new ModelOutcome.Permanent(ModelOutcome.Kind.MODEL_UNAVAILABLE);
          case 429 -> new ModelOutcome.Temporary(ModelOutcome.Cause.RATE_LIMITED);
          case 500, 503, 504, 524 -> new ModelOutcome.Temporary(ModelOutcome.Cause.SERVER_ERROR);
          case 529 -> new ModelOutcome.Temporary(ModelOutcome.Cause.OVERLOADED);
          default -> new ModelOutcome.Unexpected();
        };
    log.warn("Model provider answered {}", status);
    return outcome;
  }

  private static boolean isTimeout(Throwable e) {
    for (Throwable t = e; t != null; t = t.getCause()) {
      if (t instanceof HttpTimeoutException || t instanceof SocketTimeoutException) {
        return true;
      }
    }
    return false;
  }
}
