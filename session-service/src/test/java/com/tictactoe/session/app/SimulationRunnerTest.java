package com.tictactoe.session.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.RetryBudget;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SimulationState;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class SimulationRunnerTest {

  static final Duration PACE = Duration.ofSeconds(1);

  final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");
  final InMemorySessionRepository repository = new InMemorySessionRepository();
  final SessionFeed feed = new SessionFeed();
  final FakeEngine engine = new FakeEngine(clock, Duration.ofMillis(10));
  final List<Duration> pauses = new CopyOnWriteArrayList<>();
  final List<Runnable> executed = new ArrayList<>();
  final Pacer pacer =
      duration -> {
        pauses.add(duration);
        clock.advance(duration);
      };
  final SimulationRunner runner =
      new SimulationRunner(
          repository,
          feed,
          engine,
          new StrategyCatalog(new Random(3)),
          pacer,
          clock,
          task -> {
            executed.add(task);
            task.run();
          },
          PACE,
          () ->
              new RetryBudget(
                  clock,
                  new Random(5),
                  Duration.ofSeconds(5),
                  Duration.ofMillis(100),
                  Duration.ofSeconds(1)));
  final CreateSession createSession =
      new CreateSession(new StrategyCatalog(new Random(1)), repository, clock, 100);
  final StartSimulation startSimulation = new StartSimulation(repository, runner, clock);

  SessionFeedTest.Recorder follow(UUID sessionId) {
    SessionFeedTest.Recorder recorder = new SessionFeedTest.Recorder();
    feed.subscribe(sessionId, 0, () -> repository.findById(sessionId).orElseThrow(), recorder);
    return recorder;
  }

  Session startAndRun(String x, String o) {
    Session session = createSession.execute(x, o);
    startSimulation.execute(session.id());
    return repository.findById(session.id()).orElseThrow();
  }

  @Test
  void launchHandsTheLoopToTheExecutorAndReturns() {
    startAndRun("rule-based", "rule-based");

    assertThat(executed).hasSize(1);
  }

  @Test
  void playsAWholeGameRecordingOnlyEngineConfirmations() {
    Session done = startAndRun("rule-based", "random");

    assertThat(done.state()).isEqualTo(SimulationState.FINISHED);
    assertThat(done.gameId()).isEqualTo(FakeEngine.GAME_ID);
    assertThat(engine.creates).isEqualTo(1);
    assertThat(done.confirmedMoves()).hasSize(engine.applied.size());
    for (int i = 0; i < done.confirmedMoves().size(); i++) {
      assertThat(done.confirmedMoves().get(i).cell()).isEqualTo(engine.applied.get(i).cell());
      assertThat(done.confirmedMoves().get(i).player()).isEqualTo(Player.ofSeq(i + 1));
    }
    assertThat(done.gameStatus()).isEqualTo(engine.applied.getLast().status());
    assertThat(done.lastBoard()).isEqualTo(engine.applied.getLast().board());
    assertThat(done.endedAt()).isNotNull();
  }

  @Test
  void eachPlayerUsesItsOwnStrategy() {
    Session done = startAndRun("rule-based", "rule-based");

    // rule-based X opens in the centre; rule-based O answers in the first corner
    assertThat(done.confirmedMoves().get(0).cell())
        .isEqualTo(new com.tictactoe.session.domain.Cell(1, 1));
    assertThat(done.confirmedMoves().get(1).cell())
        .isEqualTo(new com.tictactoe.session.domain.Cell(0, 0));
    assertThat(done.gameStatus()).isEqualTo(GameStatus.DRAW);
    assertThat(done.confirmedMoves()).hasSize(9);
  }

  @Test
  void thePaceAppliesBetweenMovesOnly() {
    Session done = startAndRun("rule-based", "rule-based");

    assertThat(pauses).hasSize(done.confirmedMoves().size() - 1).containsOnly(PACE);
    assertThat(done.confirmedMoves().getFirst().confirmedAt())
        .isEqualTo(done.startedAt().plusMillis(20)); // create + submit, no pause first
  }

  @Test
  void theGameStatusIsAlwaysTheEnginesRuling() {
    engine.forcedEndSeq = 3;
    engine.forcedEndStatus = GameStatus.DRAW;

    Session done = startAndRun("random", "random");

    assertThat(done.confirmedMoves()).hasSize(3);
    assertThat(done.gameStatus()).isEqualTo(GameStatus.DRAW);
    assertThat(done.state()).isEqualTo(SimulationState.FINISHED);
    assertThat(engine.submits).hasSize(3);
  }

  @Test
  void followersSeeEveryMoveThenFinished() {
    Session session = createSession.execute("rule-based", "random");
    SessionFeedTest.Recorder recorder = follow(session.id());

    startSimulation.execute(session.id());

    Session done = repository.findById(session.id()).orElseThrow();
    List<Integer> expected = new ArrayList<>();
    for (int i = 1; i <= done.confirmedMoves().size(); i++) {
      expected.add(i);
    }
    assertThat(recorder.moveSeqs()).containsExactlyElementsOf(expected);
    assertThat(recorder.events.getLast()).isInstanceOf(FeedEvent.Finished.class);
    assertThat(recorder.isCompleted()).isTrue();
  }

  @Test
  void aFinishedSessionReleasesItsSlot() {
    startAndRun("rule-based", "rule-based");

    assertThat(repository.activeCount()).isZero();
  }
}
