package com.tictactoe.session.domain.strategy;

import static com.tictactoe.session.domain.strategy.BoardBuilder.board;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.Player;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RandomStrategyTest {

  @Test
  void onlyPicksEmptyCellsAndCoversAllOfThem() {
    Strategy strategy = new RandomStrategy(new Random(42));
    Board b = board("XO.", ".X.", "O..");
    Set<Cell> picked = new HashSet<>();

    for (int i = 0; i < 200; i++) {
      Cell cell = strategy.choose(b, Player.O);
      assertThat(b.markAt(cell)).isEqualTo(Mark.EMPTY);
      picked.add(cell);
    }

    assertThat(picked).containsExactlyInAnyOrderElementsOf(b.emptyCells());
  }

  @Test
  void aSeededRandomIsReproducible() {
    Cell a = new RandomStrategy(new Random(7)).choose(Board.empty(), Player.X);
    Cell b = new RandomStrategy(new Random(7)).choose(Board.empty(), Player.X);

    assertThat(a).isEqualTo(b);
  }

  @Test
  void aFullBoardIsNeverAsked() {
    assertThatThrownBy(
            () -> new RandomStrategy(new Random(1)).choose(board("XOX", "XOO", "OXX"), Player.X))
        .isInstanceOf(IllegalStateException.class);
  }
}
