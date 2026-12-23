package com.tictactoe.session.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.ConfirmedMove;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.RetryBudget;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SimulationState;
import com.tictactoe.session.domain.strategy.CatalogFixtures;
import com.tictactoe.session.domain.strategy.ProposedMove;
import com.tictactoe.session.domain.strategy.RuleBasedStrategy;
import com.tictactoe.session.domain.strategy.Strategy;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import com.tictactoe.session.domain.strategy.StrategyFailure;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
          CatalogFixtures.withoutModels(new Random(3)),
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
                  Duration.ofSeconds(1),
                  Duration.ofMillis(1500)));
  final CreateSession createSession =
      new CreateSession(CatalogFixtures.withoutModels(new Random(1)), repository, clock, 100, 5);
  final StartSimulation startSimulation = new StartSimulation(repository, runner, clock);

  SessionFeedTest.Recorder follow(UUID sessionId) {
    SessionFeedTest.Recorder recorder = new SessionFeedTest.Recorder();
    feed.subscribe(sessionId, 0, () -> repository.findById(sessionId).orElseThrow(), recorder);
    return recorder;
  }

  Session startAndRun(String x, String o) {
    Session session = createSession.execute(x, null, o, null);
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
    assertThat(done.confirmedMoves())
        .extracting(ConfirmedMove::origin)
        .containsOnly(MoveOrigin.strategy());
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
    Session session = createSession.execute("rule-based", null, "random", null);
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

  /** A strategy under the name "random", so the pairing stays valid in the catalog. */
  @org.junit.jupiter.api.Nested
  class StrategyPort {

    static final Duration SLOW_PACE = Duration.ofSeconds(2);

    final List<Instant> askedAt = new CopyOnWriteArrayList<>();

    SimulationRunner runnerWith(Strategy x) {
      Map<String, Strategy> strategies = new LinkedHashMap<>();
      strategies.put("random", x);
      strategies.put("rule-based", new RuleBasedStrategy());
      StrategyCatalog catalog =
          new StrategyCatalog(
              strategies, com.tictactoe.session.domain.strategy.ModelAvailability.noKey());
      return new SimulationRunner(
          repository,
          feed,
          engine,
          catalog,
          pacer,
          clock,
          Runnable::run,
          SLOW_PACE,
          () ->
              new RetryBudget(
                  clock,
                  new Random(5),
                  Duration.ofSeconds(5),
                  Duration.ofMillis(100),
                  Duration.ofSeconds(1),
                  Duration.ofMillis(1500)));
    }

    /** Thinks for {@code thinking} on the clock, then takes the first empty cell. */
    Strategy thinking(Duration thinking) {
      return (board, me) -> {
        askedAt.add(clock.instant());
        clock.advance(thinking);
        return new ProposedMove(board.emptyCells().getFirst(), MoveOrigin.model(1, thinking));
      };
    }

    Session play(Strategy x) {
      Session session = createSession.execute("random", null, "rule-based", null);
      new StartSimulation(repository, runnerWith(x), clock).execute(session.id());
      return repository.findById(session.id()).orElseThrow();
    }

    @Test
    void theProposedOriginIsRecordedWithTheMove() {
      Session done = play(thinking(Duration.ofMillis(700)));

      assertThat(done.confirmedMoves().getFirst().origin())
          .isEqualTo(MoveOrigin.model(1, Duration.ofMillis(700)));
      assertThat(done.confirmedMoves().get(1).origin()).isEqualTo(MoveOrigin.strategy());
    }

    @Test
    void thePauseIsThePaceMinusTheThinkingTime() {
      play(thinking(Duration.ofMillis(1500)));

      // X thinks 1.5 s before each of its moves after the first; O (rule-based) thinks no time.
      assertThat(pauses)
          .isNotEmpty()
          .allMatch(p -> p.equals(Duration.ofMillis(500)) || p.equals(SLOW_PACE));
      assertThat(pauses).contains(Duration.ofMillis(500), SLOW_PACE);
    }

    @Test
    void thinkingLongerThanThePacePausesNotAtAll() {
      play(thinking(Duration.ofSeconds(3)));

      assertThat(pauses).contains(Duration.ZERO).noneMatch(Duration::isNegative);
      assertThat(pauses).doesNotContain(Duration.ofSeconds(3).minus(SLOW_PACE));
    }

    @Test
    void moveOneIsNeverPausedAndEachMoveIsAskedRightAfterThePreviousConfirmation() {
      Session done = play(thinking(Duration.ofMillis(1500)));

      // X's moves are 1, 3, 5, ...: asked right after the game exists, then right after O's move.
      assertThat(askedAt.getFirst()).isEqualTo(done.startedAt().plusMillis(10));
      List<ConfirmedMove> moves = done.confirmedMoves();
      for (int i = 1; i < askedAt.size(); i++) {
        assertThat(askedAt.get(i)).isEqualTo(moves.get(2 * i - 1).confirmedAt());
      }
      assertThat(moves.getFirst().confirmedAt())
          .isEqualTo(done.startedAt().plusMillis(10 + 1500 + 10));
    }

    @Test
    void aStrategyFailureErrorsTheSessionWithItsReasonAndNoEngineCall() {
      Strategy failing =
          (board, me) -> {
            throw new StrategyFailure(ErrorReason.strategyFailed());
          };
      Session session = createSession.execute("random", null, "rule-based", null);
      SessionFeedTest.Recorder recorder = follow(session.id());

      new StartSimulation(repository, runnerWith(failing), clock).execute(session.id());

      Session done = repository.findById(session.id()).orElseThrow();
      assertThat(done.state()).isEqualTo(SimulationState.ERRORED);
      assertThat(done.error()).isEqualTo(ErrorReason.strategyFailed());
      assertThat(done.error().kind()).isNotEqualTo(ErrorReason.Kind.ENGINE_UNAVAILABLE);
      assertThat(engine.submits).isEmpty();
      assertThat(done.lastBoard()).isEqualTo(Board.empty());
      assertThat(recorder.events)
          .containsExactly(new FeedEvent.Errored(ErrorReason.strategyFailed()));
      assertThat(repository.activeCount()).isZero();
    }

    @Test
    void aStrategyFailureMidGameKeepsTheLastConfirmedMove() {
      Strategy failsOnSecondMove =
          (board, me) -> {
            if (board.emptyCells().size() < 9) {
              throw new StrategyFailure(ErrorReason.providerKeyRefused());
            }
            return new ProposedMove(
                new com.tictactoe.session.domain.Cell(1, 1), MoveOrigin.strategy());
          };

      Session done = play(failsOnSecondMove);

      assertThat(done.error()).isEqualTo(ErrorReason.providerKeyRefused());
      assertThat(done.confirmedMoves()).hasSize(2);
      assertThat(engine.submits).hasSize(2);
    }

    @Test
    void anInterruptedStrategyStopsTheLoopWithNoEngineCallAndNoReason() {
      Strategy interrupted =
          (board, me) -> {
            throw new InterruptedException("shutdown");
          };
      try {
        Session done = play(interrupted);

        assertThat(engine.submits).isEmpty();
        assertThat(done.error()).isNull();
        assertThat(done.state()).isEqualTo(SimulationState.RUNNING);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
      } finally {
        Thread.interrupted();
      }
    }

    @Test
    void aRefusedProposedMoveIsNotAskedAgain() {
      engine.submitScript.add(() ->
          new EngineOutcome.Refused(
              "urn:tictactoe:problem:cell-occupied", "That cell is already taken."));

      Session done = play(thinking(Duration.ofMillis(100)));

      assertThat(done.error().kind()).isEqualTo(ErrorReason.Kind.RULE_REFUSED);
      assertThat(askedAt).hasSize(1);
      assertThat(engine.submits).hasSize(1);
    }
  }

  @org.junit.jupiter.api.Nested
  class EngineFailures {

    @Test
    void engineDownAtStartErrorsTheSessionOnceTheCreateBudgetIsSpent() {
      engine.downUntil = java.time.Instant.MAX;
      Session session = createSession.execute("random", null, "random", null);
      SessionFeedTest.Recorder recorder = follow(session.id());

      startSimulation.execute(session.id());

      Session done = repository.findById(session.id()).orElseThrow();
      assertThat(done.state()).isEqualTo(SimulationState.ERRORED);
      assertThat(done.error())
          .isEqualTo(com.tictactoe.session.domain.ErrorReason.engineUnavailable());
      assertThat(done.gameId()).isNull();
      assertThat(done.confirmedMoves()).isEmpty();
      assertThat(done.gameStatus()).isEqualTo(GameStatus.IN_PROGRESS);
      java.time.Instant first = engine.attemptStarts.getFirst();
      assertThat(engine.attemptStarts.getLast()).isEqualTo(first.plusSeconds(5));
      assertThat(Duration.between(first, done.endedAt()))
          .isLessThanOrEqualTo(Duration.ofMillis(6500));
      assertThat(engine.submits).isEmpty();
      assertThat(recorder.events)
          .containsExactly(
              new FeedEvent.Errored(com.tictactoe.session.domain.ErrorReason.engineUnavailable()));
      assertThat(repository.activeCount()).isZero();
    }

    @Test
    void aShortOutageIsAbsorbedAndTheRetryIsTheIdenticalMove() {
      engine.outageAtSeq.put(3, Duration.ofSeconds(4));

      Session done = startAndRun("rule-based", "rule-based");

      assertThat(done.state()).isEqualTo(SimulationState.FINISHED);
      assertThat(done.error()).isNull();
      assertThat(done.confirmedMoves()).hasSize(9);
      List<FakeEngine.Call> seq3 = engine.submits.stream().filter(c -> c.seq() == 3).toList();
      assertThat(seq3).hasSizeGreaterThan(1);
      assertThat(seq3).allMatch(c -> c.equals(seq3.getFirst()));
    }

    @Test
    void anOutageOfExactlyTheBudgetIsStillAbsorbed() {
      engine.outageAtSeq.put(2, Duration.ofSeconds(5));

      Session done = startAndRun("rule-based", "rule-based");

      assertThat(done.state()).isEqualTo(SimulationState.FINISHED);
    }

    @Test
    void aLostConfirmationIsRecoveredByTheIdenticalRetryAndRecordedOnce() {
      engine.loseConfirmationOfSeq = 2;
      Session session = createSession.execute("rule-based", null, "rule-based", null);
      SessionFeedTest.Recorder recorder = follow(session.id());

      startSimulation.execute(session.id());

      Session done = repository.findById(session.id()).orElseThrow();
      assertThat(done.state()).isEqualTo(SimulationState.FINISHED);
      assertThat(done.confirmedMoves()).hasSize(engine.applied.size());
      assertThat(engine.submits.stream().filter(c -> c.seq() == 2)).hasSize(2);
      assertThat(recorder.moveSeqs()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
    }

    @Test
    void aRefusalErrorsTheSessionAtOnceNamingTheRule() {
      engine.submitScript.add(() ->
          new EngineOutcome.Refused(
              "urn:tictactoe:problem:cell-occupied", "That cell is already taken."));
      Session session = createSession.execute("rule-based", null, "random", null);
      SessionFeedTest.Recorder recorder = follow(session.id());

      startSimulation.execute(session.id());

      Session done = repository.findById(session.id()).orElseThrow();
      assertThat(done.state()).isEqualTo(SimulationState.ERRORED);
      assertThat(done.error().kind())
          .isEqualTo(com.tictactoe.session.domain.ErrorReason.Kind.RULE_REFUSED);
      assertThat(done.error().rule()).isEqualTo("urn:tictactoe:problem:cell-occupied");
      assertThat(done.error().message()).isEqualTo("That cell is already taken.");
      assertThat(engine.submits).hasSize(1);
      assertThat(done.confirmedMoves()).isEmpty();
      assertThat(done.gameId()).isEqualTo(FakeEngine.GAME_ID);
      assertThat(recorder.events).containsExactly(new FeedEvent.Errored(done.error()));
      assertThat(pauses).isEmpty();
    }

    @Test
    void aRejectedRequestErrorsTheSessionAtOnceAsEngineUnavailableWithoutRetrying() {
      engine.submitScript.add(() -> new EngineOutcome.Rejected(400));
      Session session = createSession.execute("rule-based", null, "random", null);

      startSimulation.execute(session.id());

      Session done = repository.findById(session.id()).orElseThrow();
      assertThat(done.state()).isEqualTo(SimulationState.ERRORED);
      assertThat(done.error().kind())
          .isEqualTo(com.tictactoe.session.domain.ErrorReason.Kind.ENGINE_UNAVAILABLE);
      assertThat(done.error().rule()).isNull();
      assertThat(engine.submits).hasSize(1);
      assertThat(pauses).isEmpty();
    }

    @Test
    void aLostGameMidwayErrorsTheSessionAndKeepsTheLastConfirmedBoard() {
      Session session = createSession.execute("rule-based", null, "rule-based", null);
      engine.outageAtSeq.clear();
      SessionFeedTest.Recorder recorder = follow(session.id());
      // moves 1 and 2 confirm normally, then the engine forgets the game
      engine.submitScript.add(() ->
          new EngineOutcome.Confirmed(
              engine.apply(1, Player.X, new com.tictactoe.session.domain.Cell(1, 1))));
      engine.submitScript.add(() ->
          new EngineOutcome.Confirmed(
              engine.apply(2, Player.O, new com.tictactoe.session.domain.Cell(0, 0))));
      engine.submitScript.add(EngineOutcome.GameLost::new);

      startSimulation.execute(session.id());

      Session done = repository.findById(session.id()).orElseThrow();
      assertThat(done.state()).isEqualTo(SimulationState.ERRORED);
      assertThat(done.error()).isEqualTo(com.tictactoe.session.domain.ErrorReason.gameLost());
      assertThat(done.confirmedMoves()).hasSize(2);
      assertThat(done.lastBoard()).isEqualTo(engine.applied.get(1).board());
      assertThat(done.gameStatus()).isEqualTo(GameStatus.IN_PROGRESS);
      assertThat(engine.submits).hasSize(3);
      assertThat(recorder.moveSeqs()).containsExactly(1, 2);
      assertThat(recorder.events.getLast())
          .isEqualTo(new FeedEvent.Errored(com.tictactoe.session.domain.ErrorReason.gameLost()));
    }

    @Test
    void aLongOutageMidGameErrorsTheSessionWithinTheBound() {
      engine.outageAtSeq.put(3, Duration.ofSeconds(30));

      Session done = startAndRun("rule-based", "rule-based");

      assertThat(done.state()).isEqualTo(SimulationState.ERRORED);
      assertThat(done.error())
          .isEqualTo(com.tictactoe.session.domain.ErrorReason.engineUnavailable());
      assertThat(done.confirmedMoves()).hasSize(2);
      java.time.Instant firstFailure =
          engine.attemptStarts.get(engine.creates + 2); // create + moves 1, 2, then the first seq 3
      assertThat(engine.attemptStarts.getLast()).isEqualTo(firstFailure.plusSeconds(5));
      assertThat(Duration.between(firstFailure, done.endedAt()))
          .isLessThanOrEqualTo(Duration.ofMillis(6500));
      assertThat(engine.submits.stream().filter(c -> c.seq() > 3)).isEmpty();
    }

    @Test
    void theBudgetResetsAfterEachConfirmedMove() {
      engine.outageAtSeq.put(2, Duration.ofSeconds(4));
      engine.outageAtSeq.put(3, Duration.ofSeconds(4));
      engine.outageAtSeq.put(4, Duration.ofSeconds(4));

      Session done = startAndRun("rule-based", "rule-based");

      assertThat(done.state()).isEqualTo(SimulationState.FINISHED);
    }

    @Test
    void theCreateBudgetIsSeparateFromTheMoveBudget() {
      engine.downUntil = clock.instant().plusSeconds(4);
      engine.outageAtSeq.put(1, Duration.ofSeconds(4));

      Session done = startAndRun("random", "random");

      assertThat(done.state()).isEqualTo(SimulationState.FINISHED);
    }
  }
}
