package com.tictactoe.session.slice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

/** Engine failure, retry and refusal behaviour through the real client, budget and stream. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EngineFailureSliceTest extends SliceTestSupport {

  private static final Duration GAME = Duration.ofSeconds(20);

  private String gameOf(Followed followed) throws Exception {
    return details(followed.sessionId()).get("gameId").asString();
  }

  @Test
  void aThreeSecondOutageIsAbsorbedWithNoErrorAndNoMissingOrDoubledMove() throws Exception {
    STUB.outageAtSeq = 3;
    STUB.outageLength = Duration.ofSeconds(3);

    Followed followed = play("rule-based", "rule-based", GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    assertThat(followed.moveSeqs()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
    assertThat(STUB.callsFor(gameOf(followed), 3).stream().filter(StubEngine.Call::failed))
        .isNotEmpty();
    List<StubEngine.Call> seq3 = STUB.callsFor(gameOf(followed), 3);
    assertThat(seq3)
        .allMatch(c -> c.row() == seq3.getFirst().row() && c.col() == seq3.getFirst().col());
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @Test
  void anOutageEndingJustBeforeTheDeadlineIsCaughtByTheFinalAttempt() throws Exception {
    STUB.outageAtSeq = 2;
    STUB.outageLength = Duration.ofMillis(4800);

    Followed followed = play("rule-based", "rule-based", GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    List<StubEngine.Call> seq2 = STUB.callsFor(gameOf(followed), 2);
    Instant firstFailure = seq2.getFirst().at();
    assertThat(seq2.getLast().failed()).isFalse();
    assertThat(seq2).allMatch(c -> !c.at().isAfter(firstFailure.plusMillis(5100)));
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @Test
  void aHangingEngineForUnderFiveSecondsIsAbsorbedByTheFinalAttemptAtTheDeadline()
      throws Exception {
    STUB.outageAtSeq = 2;
    STUB.outageLength = Duration.ofMillis(4500);
    STUB.outageHangs = true;

    Followed followed = play("rule-based", "rule-based", GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    assertThat(followed.moveSeqs()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
    List<StubEngine.Call> seq2 = STUB.callsFor(gameOf(followed), 2);
    Instant firstFailure = seq2.getFirst().at();
    assertThat(seq2.getFirst().failed()).isTrue();
    assertThat(seq2.getLast().failed()).isFalse();
    assertThat(seq2).allMatch(c -> !c.at().isAfter(firstFailure.plusMillis(5100)));
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @Test
  void aHangingEngineForSevenSecondsErrorsTheSessionWithinTenSeconds() throws Exception {
    STUB.outageAtSeq = 3;
    STUB.outageLength = Duration.ofSeconds(7);
    STUB.outageHangs = true;

    Followed followed = play("rule-based", "rule-based", GAME);

    Event errored = followed.terminal();
    assertThat(errored.name()).isEqualTo("errored");
    assertThat(errored.data().get("kind").asString()).isEqualTo("ENGINE_UNAVAILABLE");
    Instant firstFailure = STUB.callsFor(gameOf(followed), 3).getFirst().at();
    assertThat(Duration.between(firstFailure, errored.receivedAt()))
        .isLessThanOrEqualTo(Duration.ofSeconds(10));
    assertThat(STUB.callsFor(gameOf(followed), 3))
        .allMatch(c -> !c.at().isAfter(firstFailure.plusMillis(5100)));
    assertThat(followed.moveSeqs()).containsExactly(1, 2);
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @Test
  void aSevenSecondOutageErrorsTheSessionWithinTenSecondsOfTheFirstFailure() throws Exception {
    STUB.outageAtSeq = 3;
    STUB.outageLength = Duration.ofSeconds(7);

    Followed followed = play("rule-based", "rule-based", GAME);

    Event errored = followed.terminal();
    assertThat(errored.name()).isEqualTo("errored");
    assertThat(errored.data().get("kind").asString()).isEqualTo("ENGINE_UNAVAILABLE");
    assertThat(errored.data().get("message").asString())
        .isEqualTo("The game engine is unavailable.");
    Instant firstFailure = STUB.callsFor(gameOf(followed), 3).getFirst().at();
    assertThat(Duration.between(firstFailure, errored.receivedAt()))
        .isLessThanOrEqualTo(Duration.ofSeconds(10));
    assertThat(followed.moveSeqs()).containsExactly(1, 2);
    JsonNode details = details(followed.sessionId());
    assertThat(details.get("state").asString()).isEqualTo("ERRORED");
    assertThat(details.get("gameStatus").asString()).isEqualTo("IN_PROGRESS");
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @Test
  void anEngineDownFromTheStartErrorsTheSessionWithNoMoveAndNoGame() throws Exception {
    STUB.downFromStart = true;

    Followed followed = play("random", "random", GAME);

    assertThat(followed.terminal().data().get("kind").asString()).isEqualTo("ENGINE_UNAVAILABLE");
    assertThat(followed.moveSeqs()).isEmpty();
    JsonNode details = details(followed.sessionId());
    assertThat(details.get("gameId").isNull()).isTrue();
    assertThat(details.get("moves")).isEmpty();
    assertThat(Duration.between(STUB.creates.getFirst(), followed.terminal().receivedAt()))
        .isLessThanOrEqualTo(Duration.ofSeconds(10));
  }

  @Test
  void aSequenceConflictErrorsAtOnceWithExactlyOneCall() throws Exception {
    STUB.refuseAtSeq = 2;
    STUB.refuseStatus = 409;

    Followed followed = play("rule-based", "rule-based", GAME);

    Event errored = followed.terminal();
    assertThat(errored.data().get("kind").asString()).isEqualTo("RULE_REFUSED");
    assertThat(errored.data().get("rule").asString())
        .isEqualTo("urn:tictactoe:problem:sequence-conflict");
    assertThat(errored.data().get("message").asString())
        .isEqualTo("Each move number is accepted once and in order.");
    assertThat(STUB.callsFor(gameOf(followed), 2)).hasSize(1);
    assertThat(followed.moveSeqs()).containsExactly(1);
    assertOnlyConfirmedMovesWereStreamed(followed);
  }

  @Test
  void aGameRuleRefusalErrorsAtOnceWithExactlyOneCall() throws Exception {
    STUB.refuseAtSeq = 3;
    STUB.refuseStatus = 422;

    Followed followed = play("rule-based", "rule-based", GAME);

    assertThat(followed.terminal().data().get("rule").asString())
        .isEqualTo("urn:tictactoe:problem:cell-occupied");
    assertThat(followed.terminal().data().get("message").asString())
        .isEqualTo("That cell is already taken.");
    assertThat(STUB.callsFor(gameOf(followed), 3)).hasSize(1);
    assertThat(followed.moveSeqs()).containsExactly(1, 2);
  }

  @Test
  void anUnknownGameIsALostGame() throws Exception {
    STUB.lostGameAtSeq = 2;

    Followed followed = play("rule-based", "rule-based", GAME);

    assertThat(followed.terminal().data().get("kind").asString()).isEqualTo("GAME_LOST");
    assertThat(followed.terminal().data().get("message").asString())
        .isEqualTo("The game engine lost this game.");
    assertThat(followed.terminal().data().get("rule").isNull()).isTrue();
    assertThat(followed.moveSeqs()).containsExactly(1);
  }

  @Test
  void aLostConfirmationIsRecordedOnceWithOneMoveEvent() throws Exception {
    STUB.loseConfirmationOfSeq = 2;

    Followed followed = play("rule-based", "rule-based", GAME);

    assertThat(followed.terminal().name()).isEqualTo("finished");
    assertThat(STUB.callsFor(gameOf(followed), 2)).hasSizeGreaterThanOrEqualTo(2);
    assertThat(followed.moveSeqs()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
    assertThat(details(followed.sessionId()).get("moves")).hasSize(9);
    assertOnlyConfirmedMovesWereStreamed(followed);
  }
}
