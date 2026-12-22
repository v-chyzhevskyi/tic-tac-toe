package com.tictactoe.session.domain.strategy;

import static com.tictactoe.session.domain.strategy.BoardBuilder.board;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Player;
import org.junit.jupiter.api.Test;

class RuleBasedStrategyTest {

  private final Strategy strategy = new RuleBasedStrategy();

  @Test
  void winsWhenItCan() {
    assertThat(strategy.choose(board("XX.", "OO.", "..."), Player.X)).isEqualTo(new Cell(0, 2));
  }

  @Test
  void prefersWinningOverBlocking() {
    // O to move: O can win on (1,2); X threatens (0,2)
    assertThat(strategy.choose(board("XX.", "OO.", "X.."), Player.O)).isEqualTo(new Cell(1, 2));
  }

  @Test
  void blocksTheOpponentsLine() {
    assertThat(strategy.choose(board("XX.", ".O.", "..."), Player.O)).isEqualTo(new Cell(0, 2));
  }

  @Test
  void blocksADiagonal() {
    assertThat(strategy.choose(board("X..", ".X.", "O.."), Player.O)).isEqualTo(new Cell(2, 2));
  }

  @Test
  void takesTheCentre() {
    assertThat(strategy.choose(Board.empty(), Player.X)).isEqualTo(new Cell(1, 1));
  }

  @Test
  void takesTheFirstFreeCornerInRowMajorOrder() {
    assertThat(strategy.choose(board("...", ".X.", "..."), Player.O)).isEqualTo(new Cell(0, 0));
    assertThat(strategy.choose(board("O..", ".X.", "..X"), Player.O)).isEqualTo(new Cell(0, 2));
  }

  @Test
  void otherwiseTakesTheFirstEmptyCell() {
    // corners and centre taken, no win or block: X O X / . O . / O X X  -> X to move? use O to move
    Board b = board("XOX", ".X.", "OXO");
    assertThat(strategy.choose(b, Player.O)).isEqualTo(new Cell(1, 0));
  }

  @Test
  void aFullBoardIsNeverAsked() {
    assertThatThrownBy(() -> strategy.choose(board("XOX", "XOO", "OXX"), Player.X))
        .isInstanceOf(IllegalStateException.class);
  }
}
