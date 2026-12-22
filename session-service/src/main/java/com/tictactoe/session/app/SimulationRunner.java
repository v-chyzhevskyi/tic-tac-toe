package com.tictactoe.session.app;

import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Confirmation;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.RetryBudget;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.strategy.Strategy;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Plays each started session's game on its own (virtual) thread (ADR-0004): create the game in the
 * engine, then for each move ask the player's strategy, submit, record and publish the
 * confirmation, and wait for the pace. Move 1 is played at once; there is no wait after the last
 * move.
 */
public class SimulationRunner implements SimulationLauncher {

  private static final Logger log = LoggerFactory.getLogger(SimulationRunner.class);

  private final SessionRepository sessions;
  private final SessionFeed feed;
  private final EnginePort engine;
  private final StrategyCatalog catalog;
  private final Pacer pacer;
  private final Clock clock;
  private final Executor executor;
  private final Duration pace;
  private final Supplier<RetryBudget> budgets;

  public SimulationRunner(
      SessionRepository sessions,
      SessionFeed feed,
      EnginePort engine,
      StrategyCatalog catalog,
      Pacer pacer,
      Clock clock,
      Executor executor,
      Duration pace,
      Supplier<RetryBudget> budgets) {
    this.sessions = sessions;
    this.feed = feed;
    this.engine = engine;
    this.catalog = catalog;
    this.pacer = pacer;
    this.clock = clock;
    this.executor = executor;
    this.pace = pace;
    this.budgets = budgets;
  }

  @Override
  public void launch(UUID sessionId) {
    executor.execute(() -> run(sessionId));
  }

  void run(UUID sessionId) {
    try (MDC.MDCCloseable ignored = MDC.putCloseable("sessionId", sessionId.toString())) {
      log.info("Session running");
      play(sessionId);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      MDC.remove("gameId");
    }
  }

  private void play(UUID sessionId) throws InterruptedException {
    EngineOutcome created = engine.createGame();
    if (!(created instanceof EngineOutcome.Created(UUID gameId))) {
      throw new IllegalStateException("unhandled engine outcome: " + created);
    }
    MDC.put("gameId", gameId.toString());
    Session session = sessions.update(sessionId, s -> s.attachGame(gameId));
    while (!session.isEnded()) {
      if (!session.confirmedMoves().isEmpty()) {
        pacer.pause(pace);
      }
      int seq = session.confirmedMoves().size() + 1;
      Player player = session.nextPlayer();
      Cell cell = strategyFor(session, player).choose(session.lastBoard(), player);
      EngineOutcome outcome = engine.submitMove(gameId, seq, player, cell);
      if (!(outcome instanceof EngineOutcome.Confirmed(Confirmation confirmation))) {
        throw new IllegalStateException("unhandled engine outcome: " + outcome);
      }
      session =
          feed.publishMove(
              sessionId,
              () -> sessions.update(sessionId, s -> s.record(confirmation, clock.instant())));
      log.info(
          "Move {} confirmed: {} at ({},{}), confirmedAt={}",
          seq,
          player,
          cell.row(),
          cell.col(),
          session.confirmedMoves().getLast().confirmedAt());
    }
    log.info(
        "Session finished: {} {} in {}",
        session.gameStatus(),
        session.winner() == null ? "" : session.winner(),
        Duration.between(session.startedAt(), session.endedAt()));
  }

  private Strategy strategyFor(Session session, Player player) {
    return catalog.resolve(player == Player.X ? session.strategyX() : session.strategyO());
  }
}
