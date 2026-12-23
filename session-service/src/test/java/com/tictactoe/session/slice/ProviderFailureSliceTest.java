package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** One row of the ADR-0004 table per case, through the real client, strategy, loop and stream. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(NoPaceConfig.class)
class ProviderFailureSliceTest extends SliceTestSupport {

  private static final Duration GAME = Duration.ofSeconds(30);

  static Stream<Arguments> permanentRefusals() {
    return Stream.of(
        Arguments.of(401, "PROVIDER_KEY_REFUSED", "The model provider refused the key."),
        Arguments.of(402, "PROVIDER_CREDIT_EXHAUSTED", "The model provider credit is exhausted."),
        Arguments.of(
            403,
            "PROVIDER_MODEL_UNAVAILABLE",
            "The chosen language model is not available to this key."),
        Arguments.of(
            404,
            "PROVIDER_MODEL_UNAVAILABLE",
            "The chosen language model is not available to this key."));
  }

  @ParameterizedTest(name = "{0} ends the session as {1}")
  @MethodSource("permanentRefusals")
  void aPermanentRefusalEndsTheSessionWithNoMoveAndNoEngineSubmit(
      int status, String kind, String message) throws Exception {
    PROVIDER_STUB.status(status);

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertErroredWithNoMove(followed, kind, message);
    assertThat(PROVIDER_STUB.requests()).hasSize(1);
  }

  static Stream<Arguments> unexpectedResults() {
    return Stream.of(
        Arguments.of("400", (Consumer<StubProvider>) p -> p.status(400)),
        Arguments.of("413", (Consumer<StubProvider>) p -> p.status(413)),
        Arguments.of("418", (Consumer<StubProvider>) p -> p.status(418)),
        Arguments.of("an unknown status 599", (Consumer<StubProvider>) p -> p.status(599)),
        Arguments.of("a 200 that is not JSON", (Consumer<StubProvider>) p -> p.raw("<html>")),
        Arguments.of(
            "a 200 that is not a chat completion",
            (Consumer<StubProvider>) p -> p.raw("{\"choices\":[]}")));
  }

  @ParameterizedTest(name = "{0} is an unexpected provider failure")
  @MethodSource("unexpectedResults")
  void anUnexpectedResultEndsTheSessionAsProviderFailed(String name, Consumer<StubProvider> reply)
      throws Exception {
    reply.accept(PROVIDER_STUB);

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertErroredWithNoMove(followed, "PROVIDER_FAILED", "The model provider failed unexpectedly.");
  }

  @ParameterizedTest(name = "{0} uses one attempt, then the usable answer is the move")
  @ValueSource(strings = {"429", "500", "503", "504", "524", "529", "fault"})
  void aTemporaryFailureUsesOneAttempt(String failure) throws Exception {
    if (failure.equals("fault")) {
      PROVIDER_STUB.fault();
    } else {
      PROVIDER_STUB.status(Integer.parseInt(failure));
    }

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    JsonNode origin = moves(followed).getFirst().data().get("origin");
    assertThat(origin.get("kind").asString()).isEqualTo("MODEL");
    assertThat(origin.get("attempts").asInt()).isEqualTo(2);
    assertThat(origin.get("fallbackReason").isNull()).isTrue();
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @ParameterizedTest(name = "three temporaries ({0} …) fall back")
  @ValueSource(ints = {429, 503, 529})
  void threeTemporaryFailuresFallBackNamingTheProvider(int status) throws Exception {
    PROVIDER_STUB.status(status).fault().status(500);

    Followed followed = playWith(MODEL_VS_RANDOM, GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    JsonNode origin = moves(followed).getFirst().data().get("origin");
    assertThat(origin.get("kind").asString()).isEqualTo("FALLBACK");
    assertThat(origin.get("attempts").asInt()).isEqualTo(3);
    assertThat(origin.get("fallbackReason").asString())
        .isEqualTo("PROVIDER_TEMPORARILY_UNAVAILABLE");
  }

  private void assertErroredWithNoMove(Followed followed, String kind, String message)
      throws Exception {
    Event errored = followed.terminal();
    assertThat(errored.name()).isEqualTo("errored");
    assertThat(errored.data().get("kind").asString()).isEqualTo(kind);
    assertThat(errored.data().get("message").asString()).isEqualTo(message);
    assertThat(errored.data().toString()).doesNotContain(StubProvider.PROVIDER_TEXT);
    assertThat(followed.moveSeqs()).isEmpty();
    assertThat(STUB.calls).isEmpty();
    assertThat(details(followed.sessionId()).get("state").asString()).isEqualTo("ERRORED");
  }
}
