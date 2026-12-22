package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

/** Twenty sessions in parallel never mix their moves. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConcurrencySliceTest extends SliceTestSupport {

  @Test
  void twentyParallelSessionsEachPlayTheirOwnGame() throws Exception {
    List<Followed> games = new ArrayList<>();
    try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<Followed>> futures = new ArrayList<>();
      for (int i = 0; i < 20; i++) {
        futures.add(pool.submit(() -> play("random", "rule-based", Duration.ofSeconds(30))));
      }
      for (Future<Followed> f : futures) {
        games.add(f.get());
      }
    }

    for (Followed followed : games) {
      assertThat(followed.terminal().name()).isEqualTo("finished");
      JsonNode details = details(followed.sessionId());
      List<String> sessionBoard = new ArrayList<>();
      details.get("board").forEach(m -> sessionBoard.add(m.asString()));
      String gameId = details.get("gameId").asString();
      assertThat(sessionBoard).isEqualTo(STUB.board(gameId));
      assertThat(followed.moveSeqs()).hasSize(details.get("moves").size());
      assertOnlyConfirmedMovesWereStreamed(followed);
    }
    assertThat(games.stream().map(g -> g.sessionId()).distinct()).hasSize(20);
  }
}
