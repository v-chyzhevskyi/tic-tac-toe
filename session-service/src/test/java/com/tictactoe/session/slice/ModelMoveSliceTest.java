package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/** Model moves end to end: retries, deadlines, the worst case, refusals and our own faults. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ModelMoveSliceTest extends SliceTestSupport {

  private static final Duration GAME = Duration.ofSeconds(40);

  @Test
  void anUnusableAnswerIsAskedAgainWithTheReasonThenTheUsableOneIsTheMove() throws Exception {
    PROVIDER_STUB.answers("{\"cell\": 10}");

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    JsonNode origin = moves(followed).getFirst().data().get("origin");
    assertThat(origin.get("kind").asString()).isEqualTo("MODEL");
    assertThat(origin.get("attempts").asInt()).isEqualTo(2);
    List<StubProvider.Request> requests = PROVIDER_STUB.requests();
    assertThat(requests.get(0).prompt()).doesNotContain("unusable");
    assertThat(requests.get(1).prompt()).contains("cell 10 is off the board");
    assertThat(requests).allMatch(r -> r.model().equals("test/model-a"));
    assertThat(requests).allMatch(r -> r.authorization().equals("Bearer " + KEY.value()));
    assertOnlyConfirmedMovesWereStreamed(followed);
    assertStrategyOrigins(followed, seq -> seq % 2 == 0);
  }

  @Test
  void aRefusalToPlayIsAnUnusableAnswerNotAnError() throws Exception {
    PROVIDER_STUB.answers("I would rather not play tic-tac-toe.");

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    assertThat(moves(followed).getFirst().data().get("origin").get("attempts").asInt())
        .isEqualTo(2);
  }

  @Test
  void answersLaterThanTheAttemptLimitFallBackWithNoAnswerInTime() throws Exception {
    PROVIDER_STUB.delay(Duration.ofMillis(1_500));
    String id = createWith(MODEL_VS_RANDOM);
    BlockingQueue<Event> queue = open(id);
    assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);

    Event first = queue.poll(10, TimeUnit.SECONDS);
    PROVIDER_STUB.delay(Duration.ZERO);

    assertThat(first).isNotNull();
    assertThat(first.name()).isEqualTo("move");
    JsonNode origin = first.data().get("origin");
    assertThat(origin.get("kind").asString()).isEqualTo("FALLBACK");
    assertThat(origin.get("fallbackReason").asString()).isEqualTo("NO_ANSWER_IN_TIME");
    assertThat(origin.get("thinkingTimeMs").asLong()).isBetween(1_900L, 2_000L);
    assertThat(collect(id, queue, GAME).terminal().name()).isEqualTo("finished");
  }

  @Test
  void aPermanentRefusalOnMoveThreeKeepsMovesOneAndTwo() throws Exception {
    PROVIDER_STUB.answers("{\"cell\": 1}", "{\"cell\": 2}").status(401);

    Followed followed = playWith(MODEL_VS_MODEL, GAME);

    assertThat(followed.terminal().data().get("kind").asString()).isEqualTo("PROVIDER_KEY_REFUSED");
    assertThat(followed.moveSeqs()).containsExactly(1, 2);
    String gameId = details(followed.sessionId()).get("gameId").asString();
    assertThat(STUB.callsFor(gameId, 3)).isEmpty();
    assertThat(PROVIDER_STUB.requests())
        .extracting(StubProvider.Request::model)
        .containsExactly("test/model-a", "test/model-b", "test/model-a");
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @Test
  void anEngineRefusalOfAModelMoveErrorsAsTheEngineAndTheModelIsNotAskedAgain() throws Exception {
    STUB.refuseAtSeq = 1;
    STUB.refuseStatus = 422;

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().data().get("kind").asString()).isEqualTo("RULE_REFUSED");
    assertThat(followed.moveSeqs()).isEmpty();
    assertThat(PROVIDER_STUB.requests()).hasSize(1);
  }

  @Test
  void anEngineRefusalOfAFallbackMoveErrorsAsTheEngineWithNoSecondFallback() throws Exception {
    PROVIDER_STUB.status(503).status(503).status(503);
    STUB.refuseAtSeq = 1;
    STUB.refuseStatus = 422;

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().data().get("kind").asString()).isEqualTo("RULE_REFUSED");
    assertThat(PROVIDER_STUB.requests()).hasSize(3);
  }

  @Test
  void anUnreachableEngineIsEngineUnavailableNotAProviderError() throws Exception {
    STUB.downFromStart = true;

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().data().get("kind").asString()).isEqualTo("ENGINE_UNAVAILABLE");
    assertThat(PROVIDER_STUB.requests()).isEmpty();
  }

  @Test
  void anEngineUnreachableAfterAModelMoveIsEngineUnavailableAndTheModelIsNotAskedAgain()
      throws Exception {
    PROVIDER_STUB.answers("{\"cell\": 5}");
    STUB.outageAtSeq = 1;
    STUB.outageLength = Duration.ofMinutes(5);

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().name()).isEqualTo("errored");
    assertThat(followed.terminal().data().get("kind").asString()).isEqualTo("ENGINE_UNAVAILABLE");
    assertThat(followed.moveSeqs()).isEmpty();
    String gameId = details(followed.sessionId()).get("gameId").asString();
    assertThat(STUB.callsFor(gameId, 1))
        .hasSizeGreaterThan(1)
        .allSatisfy(call -> assertThat(List.of(call.row(), call.col())).containsExactly(1, 1));
    assertThat(PROVIDER_STUB.requests()).hasSize(1);
  }

  @Nested
  @Import(ScriptedFallbackConfig.class)
  @DirtiesContext
  class WorstCase {

    @Test
    void anAlwaysUnusableGameMakesExactlyTwentySevenCallsAndFinishes() throws Exception {
      PROVIDER_STUB.answers(java.util.Collections.nCopies(27, "no").toArray(String[]::new));

      Followed followed = playWith(MODEL_VS_MODEL, GAME);

      assertThat(followed.terminal().name()).isEqualTo("finished");
      assertThat(followed.terminal().data().get("gameStatus").asString()).isEqualTo("DRAW");
      assertThat(followed.moveSeqs()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
      assertThat(moves(followed))
          .allSatisfy(move -> {
            JsonNode origin = move.data().get("origin");
            assertThat(origin.get("kind").asString()).isEqualTo("FALLBACK");
            assertThat(origin.get("attempts").asInt()).isEqualTo(3);
            assertThat(origin.get("fallbackReason").asString()).isEqualTo("NO_USABLE_ANSWER");
          });
      assertThat(PROVIDER_STUB.requests()).hasSize(27);
      assertOnlyConfirmedMovesWereStreamed(followed);
    }
  }

  /**
   * Spec §6 Game duration at the worst-case delay, at the shortest budgets the properties allow so
   * the suite stays within its 3 min: every provider call outlasts its 1 s attempt limit, so each
   * move spends its whole 1 s thinking budget and falls back.
   */
  @Nested
  @Import(ScriptedFallbackConfig.class)
  @DirtiesContext
  class WorstCaseDelay {

    @DynamicPropertySource
    static void shortestBudgets(DynamicPropertyRegistry registry) {
      registry.add("model.thinking-time", () -> "1s");
      registry.add("model.attempt-limit", () -> "1s");
    }

    @Test
    void aGameAtTheWorstCaseDelayEndsWithinNineThinkingBudgetsAndPaces() throws Exception {
      PROVIDER_STUB.delay(Duration.ofMillis(1_500));
      Duration bound = Duration.ofSeconds(1).plusMillis(500).multipliedBy(9).plusSeconds(3);
      String id = createWith(MODEL_VS_MODEL);
      BlockingQueue<Event> queue = open(id);
      Instant started = Instant.now();
      assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);

      Followed followed = collect(id, queue, GAME);

      assertThat(followed.terminal().name()).isEqualTo("finished");
      assertThat(followed.moveSeqs()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
      assertThat(Duration.between(started, followed.terminal().receivedAt()))
          .isLessThanOrEqualTo(bound);
      assertThat(moves(followed))
          .allSatisfy(move -> {
            JsonNode origin = move.data().get("origin");
            assertThat(origin.get("kind").asString()).isEqualTo("FALLBACK");
            assertThat(origin.get("fallbackReason").asString()).isEqualTo("NO_ANSWER_IN_TIME");
            assertThat(origin.get("thinkingTimeMs").asLong()).isBetween(900L, 1_000L);
          });
      assertOnlyConfirmedMovesWereStreamed(followed);
    }
  }

  @Nested
  @Import(FaultyLanguageModelConfig.class)
  @DirtiesContext
  class OurOwnFault {

    @Test
    void aFaultInTheModelStrategyIsStrategyFailedNeverEngineUnavailable() throws Exception {
      Followed followed = playWith(MODEL_VS_RANDOM, GAME);

      Event errored = followed.terminal();
      assertThat(errored.name()).isEqualTo("errored");
      assertThat(errored.data().get("kind").asString()).isEqualTo("STRATEGY_FAILED");
      assertThat(errored.data().get("message").asString()).isEqualTo("The model strategy failed.");
      assertThat(followed.moveSeqs()).isEmpty();
    }
  }
}
