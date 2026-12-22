package com.tictactoe.engine.adapters.out.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.engine.domain.Game;
import com.tictactoe.engine.domain.GameNotFoundException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InMemoryGameRepositoryTest {

  private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
  private final InMemoryGameRepository repository = new InMemoryGameRepository();

  @Test
  void savesAndFindsAGame() {
    Game game = Game.create(UUID.randomUUID(), T0);

    repository.save(game);

    assertThat(repository.findById(game.id())).containsSame(game);
  }

  @Test
  void unknownIdIsEmpty() {
    assertThat(repository.findById(UUID.randomUUID())).isEmpty();
  }

  @Test
  void updateReplacesTheGame() {
    Game game = Game.create(UUID.randomUUID(), T0);
    repository.save(game);

    Game next = game.submit(1, com.tictactoe.engine.domain.Player.X, 0, 0, T0).game();
    repository.update(game.id(), g -> next);

    assertThat(repository.findById(game.id())).containsSame(next);
  }

  @Test
  void updateOfAnUnknownIdThrowsAndInsertsNothing() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> repository.update(unknown, g -> g))
        .isInstanceOf(GameNotFoundException.class);
    assertThat(repository.findById(unknown)).isEmpty();
  }

  @Test
  void anExceptionInsideTheUpdateLeavesTheEntryUnchanged() {
    Game game = Game.create(UUID.randomUUID(), T0);
    repository.save(game);

    assertThatThrownBy(() ->
            repository.update(
                game.id(),
                g -> {
                  throw new IllegalStateException("boom");
                }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(repository.findById(game.id())).containsSame(game);
  }
}
