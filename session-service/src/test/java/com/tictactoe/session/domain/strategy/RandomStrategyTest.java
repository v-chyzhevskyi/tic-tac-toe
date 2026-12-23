package com.tictactoe.session.domain.strategy;

import static com.tictactoe.session.domain.strategy.BoardBuilder.board;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.Player;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RandomStrategyTest {

  @Test
  void onlyPicksEmptyCellsAndCoversAllOfThem() throws Exception {
    Strategy strategy = new RandomStrategy(new Random(42));
    Board b = board("XO.", ".X.", "O..");
    Set<Cell> picked = new HashSet<>();

    for (int i = 0; i < 200; i++) {
      Cell cell = strategy.choose(b, Player.O).cell();
      assertThat(b.markAt(cell)).isEqualTo(Mark.EMPTY);
      picked.add(cell);
    }

    assertThat(picked).containsExactlyInAnyOrderElementsOf(b.emptyCells());
  }

  @Test
  void aSeededRandomIsReproducible() throws Exception {
    Cell a = new RandomStrategy(new Random(7)).choose(Board.empty(), Player.X).cell();
    Cell b = new RandomStrategy(new Random(7)).choose(Board.empty(), Player.X).cell();

    assertThat(a).isEqualTo(b);
  }

  @Test
  void itsMovesCarryTheStrategyOrigin() throws Exception {
    assertThat(new RandomStrategy(new Random(1)).choose(Board.empty(), Player.X).origin())
        .isEqualTo(MoveOrigin.strategy());
  }

  @Test
  void aFullBoardIsNeverAsked() throws Exception {
    assertThatThrownBy(
            () -> new RandomStrategy(new Random(1)).choose(board("XOX", "XOO", "OXX"), Player.X))
        .isInstanceOf(IllegalStateException.class);
  }
}
