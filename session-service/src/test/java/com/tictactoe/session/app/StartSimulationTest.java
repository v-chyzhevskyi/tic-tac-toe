package com.tictactoe.session.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SessionAlreadyStartedException;
import com.tictactoe.session.domain.SessionNotFoundException;
import com.tictactoe.session.domain.SimulationState;
import com.tictactoe.session.domain.strategy.CatalogFixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class StartSimulationTest {

  private final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");
  private final InMemorySessionRepository repository = new InMemorySessionRepository();
  private final List<UUID> launched = new CopyOnWriteArrayList<>();
  private final CreateSession createSession =
      new CreateSession(CatalogFixtures.withoutModels(new Random(1)), repository, clock, 100, 5);
  private final StartSimulation startSimulation =
      new StartSimulation(repository, launched::add, clock);

  @Test
  void startMovesTheSessionToRunningAndLaunchesItOnce() {
    Session session = createSession.execute("rule-based", null, "random", null);

    Session started = startSimulation.execute(session.id());

    assertThat(started.state()).isEqualTo(SimulationState.RUNNING);
    assertThat(started.startedAt()).isEqualTo(clock.instant());
    assertThat(launched).containsExactly(session.id());
  }

  @Test
  void aSecondStartIsRefusedAndLaunchesNothing() {
    Session session = createSession.execute("rule-based", null, "random", null);
    startSimulation.execute(session.id());

    assertThatThrownBy(() -> startSimulation.execute(session.id()))
        .isInstanceOf(SessionAlreadyStartedException.class);
    assertThat(launched).hasSize(1);
  }

  @Test
  void startingAnUnknownSessionIsNotFound() {
    assertThatThrownBy(() -> startSimulation.execute(UUID.randomUUID()))
        .isInstanceOf(SessionNotFoundException.class);
    assertThat(launched).isEmpty();
  }

  @RepeatedTest(10)
  void concurrentStartsLaunchExactlyOnce() throws Exception {
    Session session = createSession.execute("random", null, "random", null);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Boolean>> results = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
      for (int i = 0; i < 8; i++) {
        results.add(
            pool.submit(() -> {
              go.await();
              try {
                startSimulation.execute(session.id());
                return true;
              } catch (SessionAlreadyStartedException e) {
                return false;
              }
            }));
      }
      go.countDown();
      int started = 0;
      for (Future<Boolean> f : results) {
        started += f.get() ? 1 : 0;
      }
      assertThat(started).isEqualTo(1);
    }
    assertThat(launched).containsExactly(session.id());
  }
}
