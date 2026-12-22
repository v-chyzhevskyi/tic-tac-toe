package com.tictactoe.engine.domain;

import static com.tictactoe.engine.domain.GameFixtures.T0;
import static com.tictactoe.engine.domain.GameFixtures.draw;
import static com.tictactoe.engine.domain.GameFixtures.newGame;
import static com.tictactoe.engine.domain.GameFixtures.withMoves;
import static com.tictactoe.engine.domain.GameFixtures.xWinsTopRow;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class GameTest {

  private static final Instant LATER = T0.plusSeconds(100);

  @Test
  void newGameIsEmptyAndInProgress() {
    Game game = newGame();

    assertThat(game.lastSeq()).isZero();
    assertThat(game.board().marks()).hasSize(9).containsOnly(Mark.EMPTY);
    assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    assertThat(game.winner()).isNull();
    assertThat(game.winningLine()).isNull();
    assertThat(game.createdAt()).isEqualTo(T0);
    assertThat(game.lastActivityAt()).isEqualTo(T0);
  }

  @Test
  void appliesTheNextMoveAndReturnsItsConfirmation() {
    Game game = newGame();

    SubmitResult result = game.submit(1, Player.X, 1, 1, LATER);

    MoveConfirmation c = result.confirmation();
    assertThat(c.gameId()).isEqualTo(game.id());
    assertThat(c.seq()).isEqualTo(1);
    assertThat(c.player()).isEqualTo(Player.X);
    assertThat(c.cell()).isEqualTo(new Cell(1, 1));
    assertThat(c.board().markAt(new Cell(1, 1))).isEqualTo(Mark.X);
    assertThat(c.status()).isEqualTo(GameStatus.IN_PROGRESS);
    assertThat(c.appliedAt()).isEqualTo(LATER);
    assertThat(result.game().lastSeq()).isEqualTo(1);
    assertThat(result.game().lastActivityAt()).isEqualTo(LATER);
    assertThat(result.game().moves()).extracting(AppliedMove::seq).containsExactly(1);
  }

  @Test
  void playerOfAMoveIsFixedByItsNumber() {
    assertThat(Player.ofSeq(1)).isEqualTo(Player.X);
    assertThat(Player.ofSeq(2)).isEqualTo(Player.O);
    assertThat(Player.ofSeq(9)).isEqualTo(Player.X);
  }

  @Nested
  class Check1IdenticalRetry {

    @Test
    void identicalRetryReturnsTheOriginalConfirmationAndChangesNothing() {
      Game game = withMoves(new int[] {0, 0}, new int[] {1, 1}, new int[] {2, 2});
      MoveConfirmation original = game.moves().get(1).confirmation();

      SubmitResult retry = game.submit(2, Player.O, 1, 1, LATER);

      assertThat(retry.confirmation()).isSameAs(original);
      assertThat(retry.confirmation().board().markAt(new Cell(2, 2))).isEqualTo(Mark.EMPTY);
      assertThat(retry.game()).isSameAs(game);
      assertThat(retry.game().lastActivityAt()).isEqualTo(T0.plusSeconds(3));
    }

    @Test
    void identicalRetryOfTheWinningMoveIsNotGameOver() {
      Game won = xWinsTopRow();

      SubmitResult retry = won.submit(5, Player.X, 0, 2, LATER);

      assertThat(retry.confirmation().status()).isEqualTo(GameStatus.WON);
      assertThat(retry.confirmation()).isSameAs(won.moves().get(4).confirmation());
    }

    @Test
    void identicalRetryOfTheDrawingMoveReplaysTheDraw() {
      Game drawn = draw();

      assertThat(drawn.submit(9, Player.X, 2, 2, LATER).confirmation().status())
          .isEqualTo(GameStatus.DRAW);
    }

    @Test
    void anAppliedNumberNamingTheOtherPlayerIsOutOfTurn() {
      Game game = withMoves(new int[] {0, 0}, new int[] {1, 1}, new int[] {2, 2});

      assertThatThrownBy(() -> game.submit(3, Player.O, 2, 2, LATER))
          .isInstanceOf(OutOfTurnException.class);
    }
  }

  @Nested
  class Check2DifferentCellUnderAppliedSeq {

    @Test
    void differentCellUnderAnAppliedNumberIsASequenceConflict() {
      Game game = withMoves(new int[] {0, 0}, new int[] {1, 1});

      assertThatThrownBy(() -> game.submit(1, Player.X, 2, 2, LATER))
          .isInstanceOf(SequenceConflictException.class);
    }

    @Test
    void differentCellUnderTheWinningNumberIsAConflictNotGameOver() {
      Game won = xWinsTopRow();

      assertThatThrownBy(() -> won.submit(5, Player.X, 2, 2, LATER))
          .isInstanceOf(SequenceConflictException.class);
    }
  }

  @Nested
  class Check3GameOver {

    @Test
    void theNextMoveAfterAWinIsRefusedAsGameOver() {
      Game won = xWinsTopRow();

      assertThatThrownBy(() -> won.submit(6, Player.O, 2, 2, LATER))
          .isInstanceOf(GameAlreadyOverException.class);
      assertThat(won.lastSeq()).isEqualTo(5);
    }

    @Test
    void gameOverIsCheckedBeforeTheGap() {
      Game won = xWinsTopRow();

      assertThatThrownBy(() -> won.submit(8, Player.O, 2, 2, LATER))
          .isInstanceOf(GameAlreadyOverException.class);
    }

    @Test
    void aMoveAfterADrawIsGameOver() {
      Game drawn = draw();

      assertThatThrownBy(() -> drawn.submit(10, Player.O, 0, 0, LATER))
          .isInstanceOf(GameAlreadyOverException.class);
    }
  }

  @Nested
  class Check4Gap {

    @Test
    void aMoveNumberAboveTheNextIsASequenceConflict() {
      Game game = withMoves(new int[] {0, 0});

      assertThatThrownBy(() -> game.submit(3, Player.X, 2, 2, LATER))
          .isInstanceOf(SequenceConflictException.class);
    }
  }

  @Nested
  class Check5IllegalNextMove {

    @Test
    void wrongPlayerForTheNextNumberIsOutOfTurn() {
      Game game = newGame();

      assertThatThrownBy(() -> game.submit(1, Player.O, 0, 0, LATER))
          .isInstanceOf(OutOfTurnException.class);
    }

    @Test
    void anOccupiedCellIsRefused() {
      Game game = withMoves(new int[] {0, 0});

      assertThatThrownBy(() -> game.submit(2, Player.O, 0, 0, LATER))
          .isInstanceOf(CellOccupiedException.class);
      assertThat(game.board().markAt(new Cell(0, 0))).isEqualTo(Mark.X);
    }

    @Test
    void aCellOffTheBoardIsRefused() {
      Game game = newGame();

      assertThatThrownBy(() -> game.submit(1, Player.X, 5, 0, LATER))
          .isInstanceOf(CellOffBoardException.class);
      assertThatThrownBy(() -> game.submit(1, Player.X, 0, -1, LATER))
          .isInstanceOf(CellOffBoardException.class);
    }

    @Test
    void everyRuleViolationNamesItsRuleInPlainLanguage() {
      assertThat(new CellOccupiedException().getMessage()).isEqualTo("That cell is already taken.");
      assertThat(new CellOffBoardException().getMessage())
          .isEqualTo("That cell is outside the 3×3 board.");
      assertThat(new OutOfTurnException().getMessage())
          .isEqualTo("It is not this player's turn: odd move numbers are X, even are O.");
      assertThat(new GameAlreadyOverException().getMessage())
          .isEqualTo("The game is already over.");
      assertThat(new SequenceConflictException().getMessage())
          .isEqualTo("Each move number is accepted once and in order.");
    }
  }

  @Nested
  class Outcome {

    @Test
    void winOnARow() {
      Game won = xWinsTopRow();

      assertThat(won.status()).isEqualTo(GameStatus.WON);
      assertThat(won.winner()).isEqualTo(Player.X);
      assertThat(won.winningLine()).containsExactly(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2));
    }

    @Test
    void winOnAColumnForO() {
      // X(0,0) O(0,1) X(2,2) O(1,1) X(1,0) O(2,1)
      Game won =
          withMoves(
              new int[] {0, 0},
              new int[] {0, 1},
              new int[] {2, 2},
              new int[] {1, 1},
              new int[] {1, 0},
              new int[] {2, 1});

      assertThat(won.status()).isEqualTo(GameStatus.WON);
      assertThat(won.winner()).isEqualTo(Player.O);
      assertThat(won.winningLine()).containsExactly(new Cell(0, 1), new Cell(1, 1), new Cell(2, 1));
    }

    @Test
    void winOnTheMainDiagonal() {
      Game won =
          withMoves(
              new int[] {0, 0},
              new int[] {0, 1},
              new int[] {1, 1},
              new int[] {0, 2},
              new int[] {2, 2});

      assertThat(won.winningLine()).containsExactly(new Cell(0, 0), new Cell(1, 1), new Cell(2, 2));
    }

    @Test
    void winOnTheAntiDiagonal() {
      Game won =
          withMoves(
              new int[] {0, 2},
              new int[] {0, 0},
              new int[] {1, 1},
              new int[] {0, 1},
              new int[] {2, 0});

      assertThat(won.winningLine()).containsExactly(new Cell(0, 2), new Cell(1, 1), new Cell(2, 0));
    }

    @Test
    void fullBoardWithoutALineIsADraw() {
      Game drawn = draw();

      assertThat(drawn.status()).isEqualTo(GameStatus.DRAW);
      assertThat(drawn.winner()).isNull();
      assertThat(drawn.winningLine()).isNull();
      assertThat(drawn.board().marks()).doesNotContain(Mark.EMPTY);
    }

    @Test
    void winOnTheNinthMoveIsAWinNotADraw() {
      // X O X / O X O / O X X  — X completes the main diagonal on move 9
      Game won =
          withMoves(
              new int[] {0, 0},
              new int[] {0, 1},
              new int[] {0, 2},
              new int[] {1, 0},
              new int[] {1, 1},
              new int[] {1, 2},
              new int[] {2, 1},
              new int[] {2, 0},
              new int[] {2, 2});

      assertThat(won.status()).isEqualTo(GameStatus.WON);
      assertThat(won.winner()).isEqualTo(Player.X);
    }
  }

  @Test
  void movesAreAppendedInOrderAndTheBoardIsImmutable() {
    Game game = withMoves(new int[] {0, 0}, new int[] {1, 1});
    Board before = game.board();

    game.submit(3, Player.X, 2, 2, LATER);

    assertThat(game.board()).isEqualTo(before);
    assertThat(game.moves()).extracting(AppliedMove::seq).containsExactly(1, 2);
    assertThatThrownBy(() -> game.moves().add(null))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(game.moves().get(0).cell()).isEqualTo(new Cell(0, 0));
    assertThat(List.copyOf(before.marks())).hasSize(9);
  }
}
