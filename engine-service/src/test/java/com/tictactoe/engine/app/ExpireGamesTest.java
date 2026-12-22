package com.tictactoe.engine.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.engine.adapters.out.memory.InMemoryGameRepository;
import com.tictactoe.engine.domain.Game;
import com.tictactoe.engine.domain.Player;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ExpireGamesTest {

  static final class TestClock extends Clock {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    void advance(Duration d) {
      now = now.plus(d);
    }
  }

  private static final Duration TTL = Duration.ofMinutes(25);

  private final TestClock clock = new TestClock();
  private final InMemoryGameRepository repository = new InMemoryGameRepository();
  private final CreateGame createGame = new CreateGame(repository, clock);
  private final SubmitMove submitMove = new SubmitMove(repository, clock);
  private final ExpireGames expireGames = new ExpireGames(repository, clock, TTL);

  @Test
  void aGameIsKeptUntilTheTtlAfterItsLastActivityThenRemoved() {
    Game game = createGame.execute();

    clock.advance(TTL.minusSeconds(1));
    assertThat(expireGames.execute()).isZero();
    assertThat(repository.findById(game.id())).isPresent();

    clock.advance(Duration.ofSeconds(1));
    assertThat(expireGames.execute()).isEqualTo(1);
    assertThat(repository.findById(game.id())).isEmpty();
  }

  @Test
  void anAppliedMoveIsActivity() {
    Game game = createGame.execute();
    clock.advance(Duration.ofMinutes(20));
    submitMove.execute(game.id(), 1, Player.X, 0, 0);

    clock.advance(Duration.ofMinutes(20));
    expireGames.execute();

    assertThat(repository.findById(game.id())).isPresent();
  }

  @Test
  void anIdenticalRetryDoesNotExtendRetention() {
    Game game = createGame.execute();
    submitMove.execute(game.id(), 1, Player.X, 0, 0);
    clock.advance(Duration.ofMinutes(20));
    submitMove.execute(game.id(), 1, Player.X, 0, 0); // replayed, nothing applied

    clock.advance(Duration.ofMinutes(5));
    expireGames.execute();

    assertThat(repository.findById(game.id())).isEmpty();
  }
}
