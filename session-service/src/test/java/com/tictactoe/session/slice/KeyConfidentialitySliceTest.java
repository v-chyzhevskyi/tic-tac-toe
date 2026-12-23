package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;

/**
 * AC-16: neither the key (no 4-character run of it), nor a raw answer, nor provider error text
 * reaches any output: logs, stream events, details, Problem bodies, the strategies or the page.
 * AC-15: the provider is only ever asked for an offered model.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(NoPaceConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class KeyConfidentialitySliceTest extends SliceTestSupport {

  private static final String RAW_ANSWER = "RAW-ANSWER-TEXT";
  private static final Set<String> OFFERED = Set.of("test/model-a", "test/model-b");

  @Test
  void noOutputCarriesTheKeyARawAnswerOrProviderText(CapturedOutput log) throws Exception {
    List<String> outputs = new ArrayList<>();

    // (a) a full model game whose first move falls back after three raw, unusable answers
    PROVIDER_STUB.answers(RAW_ANSWER + " 1", RAW_ANSWER + " 2", RAW_ANSWER + " 3");
    Followed fallback = playWith(MODEL_VS_MODEL, Duration.ofSeconds(30));
    assertThat(fallback.terminal().name()).isEqualTo("finished");
    assertThat(moves(fallback).getFirst().data().get("origin").get("kind").asString())
        .isEqualTo("FALLBACK");
    collectOutputs(fallback, outputs);

    // (b) a game errored by a 401 whose body carries provider text
    PROVIDER_STUB.reset();
    PROVIDER_STUB.status(401);
    Followed refused = playWith(MODEL_VS_RANDOM, Duration.ofSeconds(30));
    assertThat(refused.terminal().data().get("kind").asString()).isEqualTo("PROVIDER_KEY_REFUSED");
    collectOutputs(refused, outputs);

    // every Problem body this run can produce on create, the strategies and the page
    outputs.add(
        post("/api/v1/sessions", "{\"strategyX\":\"model\",\"strategyO\":\"random\"}").body());
    outputs.add(
        post(
                "/api/v1/sessions",
                "{\"strategyX\":\"random\",\"languageModelX\":\"test/model-a\",\"strategyO\":\"random\"}")
            .body());
    outputs.add(
        post("/api/v1/sessions", "{\"strategyX\":\"minimax\",\"strategyO\":\"random\"}").body());
    outputs.add(
        post(
                "/api/v1/sessions",
                "{\"strategyX\":\"model\",\"strategyO\":\"random\",\"apiKey\":\"x\"}")
            .body());
    outputs.add(get("/api/v1/strategies").body());
    outputs.add(get("/").body());
    outputs.add(log.getAll());

    assertThat(PROVIDER_STUB.requests()).isNotEmpty();
    assertThat(PROVIDER_STUB.requests())
        .allMatch(r -> r.authorization().equals("Bearer " + KEY.value()));
    for (String output : outputs) {
      assertThat(KEY.leakIn(output)).as("a run of the key in: %s", abbreviate(output)).isNull();
      assertThat(output).doesNotContain(RAW_ANSWER).doesNotContain(StubProvider.PROVIDER_TEXT);
    }
  }

  /**
   * Spec §6.1 / sad §8 Prompt content: a prompt carries only the board, the mark and the unusable
   * reason, never the session id, the game id or the key, on a first ask or on a retry.
   */
  @Test
  void noPromptCarriesTheSessionIdTheGameIdOrTheKey() throws Exception {
    PROVIDER_STUB.answers("{\"cell\": 10}"); // the first move is asked again, with the reason

    Followed followed = playWith(MODEL_VS_MODEL, Duration.ofSeconds(30));

    assertThat(followed.terminal().name()).isEqualTo("finished");
    String gameId = details(followed.sessionId()).get("gameId").asString();
    assertThat(gameId).isNotBlank();
    List<String> prompts = PROVIDER_STUB.requests().stream().map(r -> r.body().toString()).toList();
    assertThat(prompts).hasSizeGreaterThanOrEqualTo(2).anyMatch(p -> p.contains("cell 10"));
    for (String prompt : prompts) {
      assertThat(prompt).doesNotContain(followed.sessionId()).doesNotContain(gameId);
      assertThat(KEY.leakIn(prompt)).as("a run of the key in: %s", abbreviate(prompt)).isNull();
    }
  }

  @Test
  void aCraftedUnofferedModelIsRefusedWithoutAskingTheProvider() throws Exception {
    var refused =
        post(
            "/api/v1/sessions",
            "{\"strategyX\":\"model\",\"languageModelX\":\"evil/expensive-model\","
                + "\"strategyO\":\"random\"}");

    assertThat(refused.statusCode()).isEqualTo(422);
    assertThat(json.readTree(refused.body()).get("code").asString())
        .isEqualTo("session.language_model_not_offered");
    assertThat(PROVIDER_STUB.requests()).isEmpty();
  }

  @Test
  void theProviderIsAskedOnlyForOfferedModels() throws Exception {
    Followed followed = playWith(MODEL_VS_MODEL, Duration.ofSeconds(30));

    assertThat(followed.terminal().name()).isEqualTo("finished");
    assertThat(PROVIDER_STUB.requests())
        .isNotEmpty()
        .extracting(StubProvider.Request::model)
        .allMatch(OFFERED::contains);
  }

  private void collectOutputs(Followed followed, List<String> outputs) throws Exception {
    followed.events().forEach(e -> outputs.add(e.data().toString()));
    outputs.add(get("/api/v1/sessions/" + followed.sessionId()).body());
    Followed replay =
        collect(followed.sessionId(), open(followed.sessionId()), Duration.ofSeconds(5));
    replay.events().forEach(e -> outputs.add(e.data().toString()));
  }

  private static String abbreviate(String text) {
    return text.length() <= 300 ? text : text.substring(0, 300) + "…";
  }
}
