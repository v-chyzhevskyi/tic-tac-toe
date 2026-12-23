package com.tictactoe.session.adapters.out.model;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.tictactoe.session.SentinelKey;
import com.tictactoe.session.app.ModelOutcome;
import com.tictactoe.session.app.ModelPrompt;
import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.Player;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class TogetherLanguageModelTest {

  private static final String PATH = "/v1/chat/completions";
  private static final LanguageModelName MODEL = new LanguageModelName("test/model-b");
  private static final ModelPrompt PROMPT = new ModelPrompt(Board.empty(), Player.X, null);
  private static final SentinelKey KEY = SentinelKey.generate();
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private WireMockServer provider;
  private TogetherLanguageModel client;

  @BeforeEach
  void start() {
    provider = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
    provider.start();
    client = client(URI.create(provider.baseUrl()));
  }

  @AfterEach
  void stop() {
    provider.stop();
  }

  private static TogetherLanguageModel client(URI baseUrl) {
    return new TogetherLanguageModel(
        RestClient.builder(),
        baseUrl,
        ApiKey.of(KEY.value()),
        Duration.ofMillis(500),
        Duration.ofMillis(300));
  }

  private void replyWith(int status, String body) {
    provider.stubFor(
        post(PATH)
            .willReturn(
                aResponse()
                    .withStatus(status)
                    .withHeader("Content-Type", "application/json")
                    .withBody(body)));
  }

  private static String completion(String contentJson) {
    return "{\"id\":\"c1\",\"object\":\"chat.completion\",\"model\":\"test/model-b\",\"choices\":"
        + "[{\"index\":0,\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":"
        + contentJson
        + "}}],\"usage\":{\"total_tokens\":12}}";
  }

  private static String errorBody() {
    return "{\"error\":{\"message\":\"bad key "
        + KEY.value()
        + " <html>\",\"type\":\"x\",\"code\":\"y\"}}";
  }

  @Test
  void aChatCompletionIsAnAnswerWithItsContent() {
    replyWith(200, completion("\"{\\\"cell\\\": 5}\""));

    assertThat(client.ask(MODEL, PROMPT)).isEqualTo(new ModelOutcome.Answer("{\"cell\": 5}"));
  }

  @Test
  void anEmptyOrRefusingMessageIsStillAnAnswer() {
    replyWith(200, completion("\"\""));
    assertThat(client.ask(MODEL, PROMPT)).isEqualTo(new ModelOutcome.Answer(""));

    replyWith(200, completion("null"));
    assertThat(client.ask(MODEL, PROMPT)).isEqualTo(new ModelOutcome.Answer(""));

    replyWith(200, completion("\"I would rather not play.\""));
    assertThat(client.ask(MODEL, PROMPT))
        .isEqualTo(new ModelOutcome.Answer("I would rather not play."));
  }

  @ParameterizedTest
  @ValueSource(strings = {"not json", "{}", "{\"choices\":[]}", "{\"choices\":[{}]}", "[1,2]"})
  void aTwoHundredThatIsNotAChatCompletionIsUnexpected(String body) {
    replyWith(200, body);

    assertThat(client.ask(MODEL, PROMPT)).isEqualTo(new ModelOutcome.Unexpected());
  }

  @Test
  void permanentStatusesNameTheirKind() {
    assertStatus(401, new ModelOutcome.Permanent(ModelOutcome.Kind.KEY_REFUSED));
    assertStatus(402, new ModelOutcome.Permanent(ModelOutcome.Kind.CREDIT_EXHAUSTED));
    assertStatus(403, new ModelOutcome.Permanent(ModelOutcome.Kind.MODEL_UNAVAILABLE));
    assertStatus(404, new ModelOutcome.Permanent(ModelOutcome.Kind.MODEL_UNAVAILABLE));
  }

  @Test
  void temporaryStatusesUseOneAttempt() {
    assertStatus(429, new ModelOutcome.Temporary(ModelOutcome.Cause.RATE_LIMITED));
    assertStatus(500, new ModelOutcome.Temporary(ModelOutcome.Cause.SERVER_ERROR));
    assertStatus(503, new ModelOutcome.Temporary(ModelOutcome.Cause.SERVER_ERROR));
    assertStatus(504, new ModelOutcome.Temporary(ModelOutcome.Cause.SERVER_ERROR));
    assertStatus(524, new ModelOutcome.Temporary(ModelOutcome.Cause.SERVER_ERROR));
    assertStatus(529, new ModelOutcome.Temporary(ModelOutcome.Cause.OVERLOADED));
  }

  @ParameterizedTest
  @ValueSource(ints = {400, 413, 418, 422, 501, 302})
  void everyOtherStatusIsUnexpected(int status) {
    assertStatus(status, new ModelOutcome.Unexpected());
  }

  @Test
  void aResetConnectionIsTemporary() {
    provider.stubFor(post(PATH).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

    assertThat(client.ask(MODEL, PROMPT))
        .isEqualTo(new ModelOutcome.Temporary(ModelOutcome.Cause.NO_CONNECTION));
  }

  @Test
  void noListenerIsTemporary() throws Exception {
    int closed;
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      closed = socket.getLocalPort();
    }

    assertThat(client(URI.create("http://127.0.0.1:" + closed)).ask(MODEL, PROMPT))
        .isEqualTo(new ModelOutcome.Temporary(ModelOutcome.Cause.NO_CONNECTION));
  }

  @Test
  void anAnswerSlowerThanTheReadTimeoutTimesOut() {
    provider.stubFor(
        post(PATH)
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withFixedDelay(1_000)
                    .withHeader("Content-Type", "application/json")
                    .withBody(completion("\"{\\\"cell\\\": 1}\""))));

    assertThat(client.ask(MODEL, PROMPT))
        .isEqualTo(new ModelOutcome.Temporary(ModelOutcome.Cause.TIMED_OUT));
  }

  @Test
  void aTwoHundredBodyOfOneByteOverSixtyFourKibIsUnexpectedEvenWhenItIsAChatCompletion() {
    String body = paddedTo(64 * 1024 + 1, completion("\"{\\\"cell\\\": 5}\""));

    replyWith(200, body);

    assertThat(client.ask(MODEL, PROMPT)).isEqualTo(new ModelOutcome.Unexpected());
  }

  @Test
  void aTwoHundredBodyOfExactlySixtyFourKibIsStillRead() {
    String body = paddedTo(64 * 1024, completion("\"{\\\"cell\\\": 5}\""));

    replyWith(200, body);

    assertThat(client.ask(MODEL, PROMPT)).isEqualTo(new ModelOutcome.Answer("{\"cell\": 5}"));
  }

  /** Leading JSON whitespace keeps the completion valid while making the body exactly n bytes. */
  private static String paddedTo(int bytes, String json) {
    String body = " ".repeat(bytes - json.getBytes(StandardCharsets.UTF_8).length) + json;
    assertThat(body.getBytes(StandardCharsets.UTF_8)).hasSize(bytes);
    return body;
  }

  @Test
  void aCallCutByItsWaiterIsNotLoggedAsAConnectionFailure(CapturedOutput output) throws Exception {
    provider.stubFor(
        post(PATH)
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withFixedDelay(3_000)
                    .withHeader("Content-Type", "application/json")
                    .withBody(completion("\"{\\\"cell\\\": 1}\""))));
    TogetherLanguageModel patient =
        new TogetherLanguageModel(
            RestClient.builder(),
            URI.create(provider.baseUrl()),
            ApiKey.of(KEY.value()),
            Duration.ofMillis(500),
            Duration.ofSeconds(5));
    CompletableFuture<ModelOutcome> outcome = new CompletableFuture<>();
    Thread call =
        Thread.ofVirtual()
            .start(() -> {
              try {
                outcome.complete(patient.ask(MODEL, PROMPT));
              } catch (Throwable t) {
                outcome.completeExceptionally(t);
              }
            });
    long until = System.nanoTime() + Duration.ofSeconds(2).toNanos();
    while (provider.getAllServeEvents().isEmpty() && System.nanoTime() < until) {
      Thread.sleep(10);
    }
    assertThat(provider.getAllServeEvents()).hasSize(1);

    call.interrupt(); // what ModelStrategy's cancel(true) does at the attempt deadline
    call.join(Duration.ofSeconds(2));

    assertThat(call.isAlive()).isFalse();
    assertThat(outcome)
        .isCompletedWithValue(new ModelOutcome.Temporary(ModelOutcome.Cause.TIMED_OUT));
    assertThat(output.getAll()).doesNotContain("Model provider call failed");
  }

  @Test
  void theRequestCarriesTheModelTheBearerKeyThePromptAndTheStrictSchema() {
    replyWith(200, completion("\"{\\\"cell\\\": 5}\""));

    client.ask(MODEL, new ModelPrompt(Board.empty(), Player.O, "cell 10 is off the board"));

    provider.verify(
        postRequestedFor(urlEqualTo(PATH))
            .withHeader("Authorization", equalTo("Bearer " + KEY.value()))
            .withHeader("Content-Type", equalTo("application/json")));
    List<LoggedRequest> requests = provider.findAll(postRequestedFor(urlEqualTo(PATH)));
    JsonNode body = JSON.readTree(requests.getFirst().getBodyAsString());
    assertThat(body.get("model").asString()).isEqualTo("test/model-b");
    assertThat(body.get("messages").get(0).get("role").asString()).isEqualTo("system");
    assertThat(body.get("messages").get(1).get("role").asString()).isEqualTo("user");
    assertThat(body.get("messages").get(1).get("content").asString())
        .contains("You are O.")
        .contains("cell 10 is off the board");
    JsonNode format = body.get("response_format");
    assertThat(format.get("type").asString()).isEqualTo("json_schema");
    assertThat(format.get("json_schema").get("name").asString()).isEqualTo("cell");
    assertThat(format.get("json_schema").get("strict").asBoolean()).isTrue();
    assertThat(format.get("json_schema").get("schema"))
        .isEqualTo(
            JSON.readTree(
                "{\"type\":\"object\",\"properties\":{\"cell\":{\"type\":\"integer\","
                    + "\"minimum\":1,\"maximum\":9}},\"required\":[\"cell\"],"
                    + "\"additionalProperties\":false}"));
    assertThat(body.get("max_tokens").asInt()).isPositive();
  }

  @Test
  void theRequestTurnsReasoningOffSoAThinkingModelAnswersWithTheCellWithinMaxTokens() {
    // a hybrid model thinks by default, writes its reasoning into content and spends max_tokens
    // on it (seen live: finish_reason=length, reasoning_tokens=64), so it never reaches the JSON
    replyWith(200, completion("\"{\\\"cell\\\": 5}\""));

    client.ask(MODEL, PROMPT);

    JsonNode body =
        JSON.readTree(
            provider.findAll(postRequestedFor(urlEqualTo(PATH))).getFirst().getBodyAsString());
    assertThat(body.get("reasoning")).isEqualTo(JSON.readTree("{\"enabled\":false}"));
  }

  @Test
  void neitherTheKeyNorAnyBodyIsLogged(CapturedOutput output) {
    for (int status : new int[] {401, 400, 500, 200}) {
      replyWith(status, status == 200 ? "garbage " + KEY.value() : errorBody());
      client.ask(MODEL, PROMPT);
    }

    assertThat(KEY.leakIn(output.getAll())).isNull();
    assertThat(output.getAll()).doesNotContain("bad key").doesNotContain("Empty cells");
  }

  @Test
  void atDebugTheRequestModelAndPromptAreLoggedButNeverTheKey(CapturedOutput output) {
    replyWith(200, completion("\"{\\\"cell\\\": 5}\""));

    atDebug(() -> client.ask(MODEL, PROMPT));

    assertThat(output.getAll()).contains("Model provider request").contains("test/model-b");
    assertThat(output.getAll()).contains("Empty cells");
    assertThat(KEY.leakIn(output.getAll())).isNull();
  }

  @Test
  void atDebugTheResponseStatusAndBodyAreLogged(CapturedOutput output) {
    replyWith(200, completion("\"{\\\"cell\\\": 5}\""));

    atDebug(() -> client.ask(MODEL, PROMPT));

    assertThat(output.getAll())
        .contains("Model provider answered 200")
        .contains("finish_reason")
        .contains("cell");
  }

  @Test
  void atDebugAnErrorBodyIsLoggedWithTheKeyRedactedEvenInPart(CapturedOutput output) {
    String part = KEY.value().substring(3, 11);
    replyWith(401, "{\"error\":{\"message\":\"bad key " + KEY.value() + " or " + part + "\"}}");

    atDebug(() -> client.ask(MODEL, PROMPT));

    assertThat(output.getAll()).contains("Model provider answered 401").contains("bad key");
    assertThat(KEY.leakIn(output.getAll())).isNull();
  }

  @Test
  void anEmptyContentIsAWarningThatNamesTheFinishReason(CapturedOutput output) {
    replyWith(
        200,
        "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"role\":\"assistant\","
            + "\"content\":null}}]}");

    assertThat(client.ask(MODEL, PROMPT)).isEqualTo(new ModelOutcome.Answer(""));
    assertThat(output.getAll())
        .contains("WARN")
        .contains("empty content")
        .contains("finish_reason=length");
  }

  @Test
  void aFinishReasonThatIsNotAPlainTokenIsNotLogged(CapturedOutput output) {
    replyWith(
        200, "{\"choices\":[{\"finish_reason\":\"<script>x\",\"message\":{\"content\":\"\"}}]}");

    client.ask(MODEL, PROMPT);

    assertThat(output.getAll()).contains("empty content").doesNotContain("<script>");
  }

  private static void atDebug(Runnable action) {
    Logger logger = (Logger) LoggerFactory.getLogger(TogetherLanguageModel.class);
    Level before = logger.getLevel();
    logger.setLevel(Level.DEBUG);
    try {
      action.run();
    } finally {
      logger.setLevel(before);
    }
  }

  private void assertStatus(int status, ModelOutcome expected) {
    replyWith(status, errorBody());
    assertThat(client.ask(MODEL, PROMPT)).as("status " + status).isEqualTo(expected);
  }
}
