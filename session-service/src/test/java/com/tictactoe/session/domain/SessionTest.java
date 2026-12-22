package com.tictactoe.session.domain;

import static com.tictactoe.session.domain.SessionFixtures.GAME_ID;
import static com.tictactoe.session.domain.SessionFixtures.RANDOM;
import static com.tictactoe.session.domain.SessionFixtures.RULE_BASED;
import static com.tictactoe.session.domain.SessionFixtures.T0;
import static com.tictactoe.session.domain.SessionFixtures.confirmation;
import static com.tictactoe.session.domain.SessionFixtures.created;
import static com.tictactoe.session.domain.SessionFixtures.running;
import static com.tictactoe.session.domain.SessionFixtures.withMoves;
import static com.tictactoe.session.domain.SessionFixtures.xWinsTopRowMove5;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SessionTest {

  private static final Instant LATER = T0.plusSeconds(60);

  @Test
  void aNewSessionIsCreatedWithAnEmptyBoardAndNoGame() {
    UUID id = UUID.randomUUID();
    Session session = Session.create(id, RULE_BASED, RANDOM, T0);

    assertThat(session.id()).isEqualTo(id);
    assertThat(session.strategyX()).isEqualTo(RULE_BASED);
    assertThat(session.strategyO()).isEqualTo(RANDOM);
    assertThat(session.state()).isEqualTo(SimulationState.CREATED);
    assertThat(session.gameId()).isNull();
    assertThat(session.confirmedMoves()).isEmpty();
    assertThat(session.lastBoard()).isEqualTo(Board.empty());
    assertThat(session.gameStatus()).isEqualTo(GameStatus.IN_PROGRESS);
    assertThat(session.winner()).isNull();
    assertThat(session.winningLine()).isNull();
    assertThat(session.error()).isNull();
    assertThat(session.createdAt()).isEqualTo(T0);
    assertThat(session.startedAt()).isNull();
    assertThat(session.endedAt()).isNull();
  }

  @Test
  void startMovesCreatedToRunning() {
    Session started = created().start(LATER);

    assertThat(started.state()).isEqualTo(SimulationState.RUNNING);
    assertThat(started.startedAt()).isEqualTo(LATER);
  }

  @Test
  void aSessionPlaysItsGameOnlyOnce() {
    Session runningSession = running();
    Session finished = SessionFixtures.finished();
    Session errored = running().error(ErrorReason.engineUnavailable(), LATER);

    for (Session s : new Session[] {runningSession, finished, errored}) {
      assertThatThrownBy(() -> s.start(LATER))
          .isInstanceOf(SessionAlreadyStartedException.class)
          .hasMessage("A session plays its game only once.");
    }
  }

  @Test
  void theGameIdIsAttachedOnce() {
    Session session = running();

    assertThat(session.gameId()).isEqualTo(GAME_ID);
    assertThatThrownBy(() -> session.attachGame(UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> created().attachGame(GAME_ID))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void recordingAConfirmationAppendsTheMoveAndMirrorsTheEngine() {
    Confirmation c = confirmation(Board.empty(), 1, 1, 1);

    Session session = running().record(c, LATER);

    assertThat(session.confirmedMoves())
        .containsExactly(new ConfirmedMove(1, Player.X, new Cell(1, 1), LATER));
    assertThat(session.lastBoard()).isEqualTo(c.board());
    assertThat(session.gameStatus()).isEqualTo(GameStatus.IN_PROGRESS);
    assertThat(session.state()).isEqualTo(SimulationState.RUNNING);
  }

  @Test
  void aRepeatedConfirmationOfMoveKAddsNoRow() {
    Session session = withMoves(running(), new int[] {0, 0}, new int[] {1, 1});
    Confirmation again = confirmation(Board.empty(), 1, 0, 0);

    Session after = session.record(again, LATER);

    assertThat(after.confirmedMoves()).hasSize(2);
    assertThat(after).isSameAs(session);
  }

  @Test
  void aConfirmationThatContradictsTheRecordIsAProgrammingError() {
    Session session = withMoves(running(), new int[] {0, 0});

    assertThatThrownBy(() -> session.record(confirmation(Board.empty(), 1, 2, 2), LATER))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> session.record(confirmation(session.lastBoard(), 3, 2, 2), LATER))
        .isInstanceOf(IllegalStateException.class);
    assertThat(session.confirmedMoves()).hasSize(1);
  }

  @Test
  void aWinOrDrawFinishesTheSession() {
    Session session =
        withMoves(
            running(), new int[] {0, 0}, new int[] {1, 1}, new int[] {0, 1}, new int[] {2, 1});

    Session finished = session.record(xWinsTopRowMove5(session.lastBoard()), LATER);

    assertThat(finished.state()).isEqualTo(SimulationState.FINISHED);
    assertThat(finished.gameStatus()).isEqualTo(GameStatus.WON);
    assertThat(finished.winner()).isEqualTo(Player.X);
    assertThat(finished.winningLine()).hasSize(3);
    assertThat(finished.endedAt()).isEqualTo(LATER);
    assertThat(finished.confirmedMoves()).hasSize(5);
  }

  @Test
  void anErroredSessionKeepsTheLastConfirmedGameStatus() {
    Session session = withMoves(running(), new int[] {0, 0});

    Session errored = session.error(ErrorReason.gameLost(), LATER);

    assertThat(errored.state()).isEqualTo(SimulationState.ERRORED);
    assertThat(errored.gameStatus()).isEqualTo(GameStatus.IN_PROGRESS);
    assertThat(errored.lastBoard()).isEqualTo(session.lastBoard());
    assertThat(errored.error()).isEqualTo(ErrorReason.gameLost());
    assertThat(errored.endedAt()).isEqualTo(LATER);
  }

  @Test
  void aSessionCanErrorBeforeItHasAGame() {
    Session errored = created().start(T0).error(ErrorReason.engineUnavailable(), LATER);

    assertThat(errored.state()).isEqualTo(SimulationState.ERRORED);
    assertThat(errored.gameId()).isNull();
  }

  @Test
  void noTransitionLeavesFinishedOrErrored() {
    Session errored = running().error(ErrorReason.engineUnavailable(), LATER);
    Session finished = SessionFixtures.finished();

    assertThatThrownBy(() -> errored.record(confirmation(Board.empty(), 1, 0, 0), LATER))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> errored.error(ErrorReason.gameLost(), LATER))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> finished.error(ErrorReason.gameLost(), LATER))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> created().error(ErrorReason.gameLost(), LATER))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void errorReasonsCarryPlainLanguageMessages() {
    assertThat(ErrorReason.engineUnavailable())
        .isEqualTo(
            new ErrorReason(
                ErrorReason.Kind.ENGINE_UNAVAILABLE, "The game engine is unavailable.", null));
    assertThat(ErrorReason.gameLost().message()).isEqualTo("The game engine lost this game.");
    ErrorReason refused =
        ErrorReason.ruleRefused(
            "urn:tictactoe:problem:cell-occupied", "That cell is already taken.");
    assertThat(refused.kind()).isEqualTo(ErrorReason.Kind.RULE_REFUSED);
    assertThat(refused.rule()).isEqualTo("urn:tictactoe:problem:cell-occupied");
    assertThat(refused.message()).isEqualTo("That cell is already taken.");
    assertThatThrownBy(() -> new ErrorReason(ErrorReason.Kind.RULE_REFUSED, "x", null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void domainHasNoSpringImports() throws IOException {
    try (Stream<Path> files = Files.walk(Path.of("src/main/java/com/tictactoe/session/domain"))) {
      assertThat(
              files
                  .filter(p -> p.toString().endsWith(".java"))
                  .filter(p -> read(p).contains("import org.springframework")))
          .isEmpty();
    }
  }

  private static String read(Path p) {
    try {
      return Files.readString(p);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
