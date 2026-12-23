package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

/**
 * Thinking counts towards the pace (AC-17), Start never waits for the provider, and model sessions
 * held at their budget never slow a non-model game. The slice pace is 500 ms.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ModelPaceSliceTest extends SliceTestSupport {

  private static final long PACE_MS = 500;
  private static final long DELAY_MS = 300;

  @Test
  void theThinkingTimeIsPartOfThePaceNeverAddedToIt() throws Exception {
    PROVIDER_STUB.delay(Duration.ofMillis(DELAY_MS));

    Followed followed = playWith(MODEL_VS_MODEL, Duration.ofSeconds(30));

    assertThat(followed.terminal().name()).isEqualTo("finished");
    String gameId = details(followed.sessionId()).get("gameId").asString();
    List<StubProvider.Request> asked = PROVIDER_STUB.requests();
    for (int seq = 2; seq <= followed.moveSeqs().size(); seq++) {
      Instant previousSubmit = STUB.callsFor(gameId, seq - 1).getLast().at();
      Instant askedAt = asked.get(seq - 1).at();
      Instant submit = STUB.callsFor(gameId, seq).getFirst().at();

      assertThat(Duration.between(previousSubmit, askedAt).toMillis())
          .as("seq %d is asked right after seq %d is confirmed", seq, seq - 1)
          .isBetween(0L, 150L);
      long afterAnswer = Duration.between(askedAt, submit).toMillis() - DELAY_MS;
      assertThat(afterAnswer)
          .as("seq %d is submitted about pace - delay after the answer", seq)
          .isBetween(PACE_MS - DELAY_MS - 50, PACE_MS - DELAY_MS + 150);
      assertThat(Duration.between(previousSubmit, submit).toMillis())
          .as("seq %d never waits a full pace after thinking", seq)
          .isLessThan(PACE_MS + DELAY_MS - 100);
    }
  }

  @Test
  void startStaysFastAndNonModelGamesKeepTheirPaceWhileFiveModelSessionsThink() throws Exception {
    PROVIDER_STUB.delay(Duration.ofSeconds(10));
    List<Long> startMs = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      String id = createWith(MODEL_VS_MODEL);
      long t0 = System.nanoTime();
      HttpResponse<String> started = post("/api/v1/sessions/" + id + "/start", null);
      startMs.add((System.nanoTime() - t0) / 1_000_000);
      assertThat(started.statusCode()).isEqualTo(202);
    }

    Followed random = play("random", "rule-based", Duration.ofSeconds(15));

    assertThat(startMs.stream().sorted().toList().get(4)).isLessThanOrEqualTo(300L);
    assertThat(random.terminal().name()).isEqualTo("finished");
    assertThat(PROVIDER_STUB.requests()).hasSizeGreaterThanOrEqualTo(5);
  }
}
