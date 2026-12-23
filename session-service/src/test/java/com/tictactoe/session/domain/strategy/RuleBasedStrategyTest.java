package com.tictactoe.session.domain.strategy;

import static com.tictactoe.session.domain.strategy.BoardBuilder.board;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.Player;
import org.junit.jupiter.api.Test;

class RuleBasedStrategyTest {

  private final Strategy strategy = new RuleBasedStrategy();

  @Test
  void itsMovesCarryTheStrategyOrigin() throws Exception {
    assertThat(strategy.choose(Board.empty(), Player.X).origin()).isEqualTo(MoveOrigin.strategy());
  }

  @Test
  void winsWhenItCan() throws Exception {
    assertThat(strategy.choose(board("XX.", "OO.", "..."), Player.X).cell())
        .isEqualTo(new Cell(0, 2));
  }

  @Test
  void prefersWinningOverBlocking() throws Exception {
    // O to move: O can win on (1,2); X threatens (0,2)
    assertThat(strategy.choose(board("XX.", "OO.", "X.."), Player.O).cell())
        .isEqualTo(new Cell(1, 2));
  }

  @Test
  void blocksTheOpponentsLine() throws Exception {
    assertThat(strategy.choose(board("XX.", ".O.", "..."), Player.O).cell())
        .isEqualTo(new Cell(0, 2));
  }

  @Test
  void blocksADiagonal() throws Exception {
    assertThat(strategy.choose(board("X..", ".X.", "O.."), Player.O).cell())
        .isEqualTo(new Cell(2, 2));
  }

  @Test
  void takesTheCentre() throws Exception {
    assertThat(strategy.choose(Board.empty(), Player.X).cell()).isEqualTo(new Cell(1, 1));
  }

  @Test
  void takesTheFirstFreeCornerInRowMajorOrder() throws Exception {
    assertThat(strategy.choose(board("...", ".X.", "..."), Player.O).cell())
        .isEqualTo(new Cell(0, 0));
    assertThat(strategy.choose(board("O..", ".X.", "..X"), Player.O).cell())
        .isEqualTo(new Cell(0, 2));
  }

  @Test
  void otherwiseTakesTheFirstEmptyCell() throws Exception {
    // corners and centre taken, no win or block: X O X / . O . / O X X  -> X to move? use O to move
    Board b = board("XOX", ".X.", "OXO");
    assertThat(strategy.choose(b, Player.O).cell()).isEqualTo(new Cell(1, 0));
  }

  @Test
  void aFullBoardIsNeverAsked() throws Exception {
    assertThatThrownBy(() -> strategy.choose(board("XOX", "XOO", "OXX"), Player.X))
        .isInstanceOf(IllegalStateException.class);
  }
}
