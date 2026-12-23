package com.tictactoe.engine.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.engine.adapters.out.memory.InMemoryGameRepository;
import com.tictactoe.engine.domain.Game;
import com.tictactoe.engine.domain.GameNotFoundException;
import com.tictactoe.engine.domain.Mark;
import com.tictactoe.engine.domain.MoveConfirmation;
import com.tictactoe.engine.domain.Player;
import com.tictactoe.engine.domain.SequenceConflictException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class SubmitMoveTest {

  private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
  private final InMemoryGameRepository repository = new InMemoryGameRepository();
  private final CreateGame createGame = new CreateGame(repository, clock);
  private final SubmitMove submitMove = new SubmitMove(repository, clock);
  private final GetGame getGame = new GetGame(repository);

  @Test
  void createsAnEmptyGameWithAFreshId() {
    Game a = createGame.execute();
    Game b = createGame.execute();

    assertThat(a.id()).isNotEqualTo(b.id());
    assertThat(a.lastSeq()).isZero();
    assertThat(a.createdAt()).isEqualTo(clock.instant());
    assertThat(getGame.execute(a.id())).isSameAs(a);
  }

  @Test
  void submitAppliesAndStoresTheMove() {
    Game game = createGame.execute();

    MoveConfirmation c = submitMove.execute(game.id(), 1, Player.X, 0, 0);

    assertThat(c.appliedAt()).isEqualTo(clock.instant());
    assertThat(getGame.execute(game.id()).lastSeq()).isEqualTo(1);
  }

  @Test
  void unknownGameRaisesGameNotFoundWithoutCreatingAnEntry() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> submitMove.execute(unknown, 1, Player.X, 0, 0))
        .isInstanceOf(GameNotFoundException.class);
    assertThatThrownBy(() -> getGame.execute(unknown)).isInstanceOf(GameNotFoundException.class);
    assertThat(repository.findById(unknown)).isEmpty();
  }

  @Test
  void aMoveWithoutANumberIsTheNextOne() {
    Game game = createGame.execute();
    submitMove.execute(game.id(), 1, Player.X, 0, 0);

    MoveConfirmation c = submitMove.executeNext(game.id(), Player.O, 1, 1);

    assertThat(c.seq()).isEqualTo(2);
    assertThat(getGame.execute(game.id()).lastSeq()).isEqualTo(2);
  }

  @RepeatedTest(20)
  void twoIdenticalSubmissionsAtOnceApplyOnceAndShareTheConfirmation() throws Exception {
    Game game = createGame.execute();

    List<Object> results = race(game.id(), new int[] {1, 1}, new int[] {1, 1});

    assertThat(results).allMatch(r -> r instanceof MoveConfirmation);
    assertThat(results.get(0)).isSameAs(results.get(1));
    assertThat(getGame.execute(game.id()).board().marks()).containsOnlyOnce(Mark.X);
  }

  @RepeatedTest(20)
  void twoDifferentSubmissionsAtOnceApplyOneAndRefuseTheOther() throws Exception {
    Game game = createGame.execute();

    List<Object> results = race(game.id(), new int[] {0, 0}, new int[] {2, 2});

    assertThat(results).filteredOn(r -> r instanceof MoveConfirmation).hasSize(1);
    assertThat(results).filteredOn(r -> r instanceof SequenceConflictException).hasSize(1);
    assertThat(getGame.execute(game.id()).board().marks()).containsOnlyOnce(Mark.X);
    assertThat(getGame.execute(game.id()).lastSeq()).isEqualTo(1);
  }

  private List<Object> race(UUID gameId, int[] first, int[] second) throws Exception {
    CountDownLatch go = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      List<Future<Object>> futures = new ArrayList<>();
      for (int[] cell : List.of(first, second)) {
        futures.add(
            pool.submit(() -> {
              go.await();
              try {
                return submitMove.execute(gameId, 1, Player.X, cell[0], cell[1]);
              } catch (RuntimeException e) {
                return e;
              }
            }));
      }
      go.countDown();
      List<Object> results = new ArrayList<>();
      for (Future<Object> f : futures) {
        results.add(f.get());
      }
      return results;
    }
  }
}
