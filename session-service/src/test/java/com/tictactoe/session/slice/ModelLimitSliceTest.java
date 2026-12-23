package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The model-session limit (at most 5), and the no-key path end to end. Fresh counters per test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ModelLimitSliceTest extends SliceTestSupport {

  private static final String MODEL_LIMIT_PROBLEM =
      """
      {"type":"urn:tictactoe:problem:model-session-limit-reached",
       "title":"Too many games with a language model","status":422,
       "detail":"Too many games with a language model are running. Try again shortly.",
       "code":"session.model_limit_reached"}
      """;

  @Test
  void theSixthModelCreateIsRefusedWhileOthersAreAcceptedAndAFinishedOneFreesItsSlot()
      throws Exception {
    List<String> ids = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      ids.add(createWith(i % 2 == 0 ? MODEL_VS_RANDOM : MODEL_VS_MODEL));
    }

    HttpResponse<String> sixth = post("/api/v1/sessions", MODEL_VS_RANDOM);
    assertThat(sixth.statusCode()).isEqualTo(422);
    assertThat(json.readTree(sixth.body())).isEqualTo(json.readTree(MODEL_LIMIT_PROBLEM));
    assertThat(create("random", "rule-based")).isNotBlank();

    BlockingQueueAndId first = start(ids.getFirst());
    assertThat(collect(first.id(), first.queue(), Duration.ofSeconds(20)).terminal().name())
        .isEqualTo("finished");
    assertThat(post("/api/v1/sessions", MODEL_VS_RANDOM).statusCode()).isEqualTo(201);
  }

  @Test
  void twentySimultaneousModelCreatesAcceptExactlyFive() throws Exception {
    CountDownLatch go = new CountDownLatch(1);
    List<Integer> statuses = new ArrayList<>();
    try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<HttpResponse<String>>> futures = new ArrayList<>();
      for (int i = 0; i < 20; i++) {
        futures.add(
            pool.submit(() -> {
              go.await();
              return post("/api/v1/sessions", MODEL_VS_MODEL);
            }));
      }
      go.countDown();
      for (Future<HttpResponse<String>> f : futures) {
        statuses.add(f.get().statusCode());
      }
    }

    assertThat(statuses.stream().filter(s -> s == 201)).hasSize(5);
    assertThat(statuses.stream().filter(s -> s == 422)).hasSize(15);
    assertThat(create("rule-based", "random")).isNotBlank();
  }

  private record BlockingQueueAndId(String id, java.util.concurrent.BlockingQueue<Event> queue) {}

  private BlockingQueueAndId start(String id) throws Exception {
    var queue = open(id);
    assertThat(post("/api/v1/sessions/" + id + "/start", null).statusCode()).isEqualTo(202);
    return new BlockingQueueAndId(id, queue);
  }

  /** The operator configured no key: the model strategy is offered as unavailable. */
  @Nested
  class WithoutAKey {

    @DynamicPropertySource
    static void noKey(DynamicPropertyRegistry registry) {
      registry.add("model.api-key", () -> "");
    }

    @Test
    void theStrategiesSayUnavailableAModelCreateIsRefusedAndARandomGameFinishes() throws Exception {
      assertThat(json.readTree(get("/api/v1/strategies").body()))
          .isEqualTo(
              json.readTree(
                  """
                  {"strategies":["random","rule-based"],
                   "modelStrategy":{"id":"model","available":false,
                    "unavailableReason":"No model provider key is configured.",
                    "languageModels":null,"defaultLanguageModel":null}}
                  """));

      HttpResponse<String> refused = post("/api/v1/sessions", MODEL_VS_RANDOM);
      assertThat(refused.statusCode()).isEqualTo(422);
      assertThat(json.readTree(refused.body()).get("code").asString())
          .isEqualTo("session.model_unavailable");

      Followed followed = play("random", "rule-based", Duration.ofSeconds(15));
      assertThat(followed.terminal().name()).isEqualTo("finished");
      assertStrategyOrigins(followed, seq -> true);
      assertThat(PROVIDER_STUB.requests()).isEmpty();
    }
  }
}
