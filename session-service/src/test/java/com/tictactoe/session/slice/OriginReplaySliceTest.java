package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

/** Origins are recorded once and replayed identically: live, from scratch, after a reconnect. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OriginReplaySliceTest extends SliceTestSupport {

  @Test
  void liveReplayedReconnectedAndDetailOriginsAreIdenticalAndARetryRecordsOneOrigin()
      throws Exception {
    PROVIDER_STUB.answers("no", "no", "no"); // move 1 falls back; later X moves are the model's
    STUB.loseConfirmationOfSeq = 3; // move 3 is applied, its answer lost, the retry replayed

    Followed live = playWith(MODEL_VS_RANDOM, Duration.ofSeconds(30));
    assertThat(live.terminal().name()).isEqualTo("finished");
    String id = live.sessionId();

    List<String> liveOrigins = origins(moves(live));
    List<String> fromScratch = origins(moves(collect(id, open(id), Duration.ofSeconds(5))));
    List<String> afterTwo = origins(moves(collect(id, open(id, "2"), Duration.ofSeconds(5))));
    List<String> inDetails = new ArrayList<>();
    details(id).get("moves").forEach(m -> inDetails.add(m.get("origin").toString()));

    assertThat(fromScratch).isEqualTo(liveOrigins);
    assertThat(inDetails).isEqualTo(liveOrigins);
    assertThat(afterTwo).isEqualTo(liveOrigins.subList(2, liveOrigins.size()));

    JsonNode first = json.readTree(liveOrigins.getFirst());
    assertThat(first.get("kind").asString()).isEqualTo("FALLBACK");
    assertThat(first.get("fallbackReason").asString()).isEqualTo("NO_USABLE_ANSWER");
    JsonNode third = json.readTree(liveOrigins.get(2));
    assertThat(third.get("kind").asString()).isEqualTo("MODEL");
    assertThat(third.get("attempts").asInt()).isEqualTo(1);

    String gameId = details(id).get("gameId").asString();
    assertThat(STUB.callsFor(gameId, 3)).hasSizeGreaterThanOrEqualTo(2);
    assertThat(live.moveSeqs()).doesNotHaveDuplicates();
    long xModelMoves = live.moveSeqs().stream().filter(seq -> seq % 2 == 1).count();
    assertThat(PROVIDER_STUB.requests()).hasSize(3 + (int) (xModelMoves - 1));
    assertOnlyConfirmedMovesWereStreamed(live);
  }

  private static List<String> origins(List<Event> moves) {
    return moves.stream().map(e -> e.data().get("origin").toString()).toList();
  }
}
