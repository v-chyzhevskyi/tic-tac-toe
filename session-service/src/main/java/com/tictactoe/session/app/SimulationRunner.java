package com.tictactoe.session.app;

import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Confirmation;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.RetryBudget;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.strategy.Strategy;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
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
    } catch (RuntimeException e) {
      log.error("Simulation failed unexpectedly", e);
      endIfRunning(sessionId, ErrorReason.engineUnavailable());
    } finally {
      MDC.remove("gameId");
    }
  }

  private void play(UUID sessionId) throws InterruptedException {
    EngineOutcome created = withRetry(engine::createGame);
    if (!(created instanceof EngineOutcome.Created(UUID gameId))) {
      end(sessionId, reasonFor(created));
      return;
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
      // The same (seq, cell) is resent on every retry: the strategy is asked once per seq.
      EngineOutcome outcome = withRetry(() -> engine.submitMove(gameId, seq, player, cell));
      if (!(outcome instanceof EngineOutcome.Confirmed(Confirmation confirmation))) {
        end(sessionId, reasonFor(outcome));
        return;
      }
      session =
          feed.publishMove(
              sessionId,
              () ->
                  sessions.update(
                      sessionId,
                      s -> s.record(confirmation, MoveOrigin.strategy(), clock.instant())));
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

  /**
   * One engine call under a fresh retry budget (ADR-0005): an unavailable engine is retried after a
   * jittered backoff until the budget is spent; any other outcome returns at once.
   */
  private EngineOutcome withRetry(Supplier<EngineOutcome> call) throws InterruptedException {
    RetryBudget budget = budgets.get();
    while (true) {
      Instant attemptStartedAt = clock.instant();
      EngineOutcome outcome = call.get();
      if (!outcome.retryable()) {
        return outcome;
      }
      Optional<Duration> wait = budget.onFailure(attemptStartedAt);
      if (wait.isEmpty()) {
        return outcome;
      }
      log.debug("Engine unavailable ({}), retrying in {}", outcome, wait.get());
      pacer.pause(wait.get());
    }
  }

  private static ErrorReason reasonFor(EngineOutcome outcome) {
    return switch (outcome) {
      case EngineOutcome.Refused(String rule, String message) ->
          ErrorReason.ruleRefused(rule, message);
      case EngineOutcome.GameLost lost -> ErrorReason.gameLost();
      case EngineOutcome.Unavailable unavailable -> ErrorReason.engineUnavailable();
      case EngineOutcome.Rejected rejected -> ErrorReason.engineUnavailable();
      case EngineOutcome.Created created ->
          throw new IllegalStateException("not a failure: " + created);
      case EngineOutcome.Confirmed confirmed ->
          throw new IllegalStateException("not a failure: " + confirmed);
    };
  }

  /** Errors the session (releasing its slot) and publishes {@code errored} under the feed lock. */
  private void end(UUID sessionId, ErrorReason reason) {
    Session ended =
        feed.publishEnd(
            sessionId, () -> sessions.update(sessionId, s -> s.error(reason, clock.instant())));
    log.info(
        "Session errored: {} ({}) after {}",
        reason.kind(),
        reason.message(),
        Duration.between(ended.startedAt(), ended.endedAt()));
  }

  private void endIfRunning(UUID sessionId, ErrorReason reason) {
    try {
      sessions.findById(sessionId).filter(s -> !s.isEnded()).ifPresent(s -> end(sessionId, reason));
    } catch (RuntimeException e) {
      log.error("Could not end the session after a failure", e);
    }
  }

  private Strategy strategyFor(Session session, Player player) {
    return catalog.resolve(player == Player.X ? session.strategyX() : session.strategyO());
  }
}
