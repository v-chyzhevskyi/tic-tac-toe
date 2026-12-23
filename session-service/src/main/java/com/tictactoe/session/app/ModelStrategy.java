package com.tictactoe.session.app;

import com.tictactoe.session.domain.AnswerReader;
import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.ThinkingBudget;
import com.tictactoe.session.domain.strategy.ProposedMove;
import com.tictactoe.session.domain.strategy.RandomStrategy;
import com.tictactoe.session.domain.strategy.Strategy;
import com.tictactoe.session.domain.strategy.StrategyFailure;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Asks one language model for each move, within one thinking budget (ADR-0003). Each attempt runs
 * on a helper thread and is awaited for at most the attempt limit or the time left; an answer that
 * comes later is never read. A usable answer is the move ("model"); an unusable one is asked again
 * with the reason; a temporary provider failure uses one attempt. When the budget runs out, a
 * uniformly random empty cell is the move ("fallback"). A permanent refusal, any other provider
 * failure, or a fault in this code ends the session ({@link StrategyFailure}). An interrupt cancels
 * the call and wins over any fallback (spec §6 Shutdown). The prompt, the raw answer and provider
 * text are never logged (AC-16).
 */
public final class ModelStrategy implements Strategy {

  private static final Logger log = LoggerFactory.getLogger(ModelStrategy.class);

  /** Starts the thinking budget of one move at the moment it was asked. */
  @FunctionalInterface
  public interface Budgets {
    ThinkingBudget start(Instant askedAt);
  }

  private final LanguageModelName model;
  private final LanguageModel languageModel;
  private final Clock clock;
  private final Executor executor;
  private final RandomStrategy fallback;
  private final Budgets budgets;

  public ModelStrategy(
      LanguageModelName model,
      LanguageModel languageModel,
      Clock clock,
      Executor executor,
      Random random,
      Budgets budgets) {
    this.model = Objects.requireNonNull(model);
    this.languageModel = Objects.requireNonNull(languageModel);
    this.clock = Objects.requireNonNull(clock);
    this.executor = Objects.requireNonNull(executor);
    this.fallback = new RandomStrategy(Objects.requireNonNull(random));
    this.budgets = Objects.requireNonNull(budgets);
  }

  /** The one language model this strategy asks. */
  public LanguageModelName languageModel() {
    return model;
  }

  @Override
  public ProposedMove choose(Board board, Player me) throws InterruptedException {
    try {
      return think(board, me);
    } catch (InterruptedException | StrategyFailure e) {
      throw e;
    } catch (RuntimeException e) {
      requireNotInterrupted(); // at shutdown a rejected call is the interrupt, not a fault
      log.error("The model strategy failed: {}", e.getClass().getName());
      throw new StrategyFailure(ErrorReason.strategyFailed());
    }
  }

  private ProposedMove think(Board board, Player me) throws InterruptedException {
    Strategy.requireEmptyCell(board);
    int seq = 10 - board.emptyCells().size();
    ThinkingBudget budget = budgets.start(clock.instant());
    String lastReason = null;
    while (budget.canAttempt()) {
      requireNotInterrupted();
      int attempt = budget.nextAttempt();
      Duration wait = budget.nextWait();
      Instant started = clock.instant();
      ModelOutcome outcome = attempt(new ModelPrompt(board, me, lastReason), wait, started);
      long tookMs = Duration.between(started, clock.instant()).toMillis();
      switch (outcome) {
        case null -> {
          budget.onAttemptTimedOut();
          warnAttempt(seq, attempt, "no answer in time", tookMs);
        }
        case ModelOutcome.Answer(String text) -> {
          switch (AnswerReader.read(text, board)) {
            case AnswerReader.Reading.Usable(Cell cell) -> {
              logAttempt(seq, attempt, "usable answer", tookMs);
              return new ProposedMove(cell, MoveOrigin.model(attempt, budget.elapsed()));
            }
            case AnswerReader.Reading.Unusable(String reason) -> {
              budget.onUnusable();
              lastReason = reason;
              warnAttempt(seq, attempt, "unusable answer", tookMs);
              log.debug("Model attempt {} for move {} was unusable: {}", attempt, seq, reason);
            }
          }
        }
        case ModelOutcome.Temporary(ModelOutcome.Cause cause) -> {
          if (cause == ModelOutcome.Cause.TIMED_OUT) {
            budget.onAttemptTimedOut();
          } else {
            budget.onTemporary();
          }
          warnAttempt(seq, attempt, "temporary " + cause, tookMs);
        }
        case ModelOutcome.Permanent(ModelOutcome.Kind kind) -> {
          logAttempt(seq, attempt, "permanent " + kind, tookMs);
          throw new StrategyFailure(reasonFor(kind));
        }
        case ModelOutcome.Unexpected unexpected -> {
          logAttempt(seq, attempt, "unexpected", tookMs);
          throw new StrategyFailure(ErrorReason.providerFailed());
        }
      }
    }
    requireNotInterrupted();
    Cell cell = fallback.pick(board);
    MoveOrigin origin =
        MoveOrigin.fallback(budget.attemptsUsed(), budget.elapsed(), budget.fallbackReason());
    log.warn(
        "Move {} fell back after {} attempts: {}",
        seq,
        origin.attempts(),
        origin.fallbackReason().wording());
    return new ProposedMove(cell, origin);
  }

  /**
   * One call on a helper thread, awaited for at most {@code wait}. Returns null when no answer came
   * in time (the call is cancelled, and an answer that took longer is never read).
   */
  private ModelOutcome attempt(ModelPrompt prompt, Duration wait, Instant started)
      throws InterruptedException {
    Map<String, String> context = MDC.getCopyOfContextMap();
    FutureTask<ModelOutcome> call =
        new FutureTask<>(() -> {
          if (context != null) {
            MDC.setContextMap(context); // the provider's logs name the session and the game
          }
          try {
            return languageModel.ask(model, prompt);
          } finally {
            MDC.clear();
          }
        });
    executor.execute(call);
    ModelOutcome outcome;
    try {
      outcome = call.get(Math.max(wait.toNanos(), 0), TimeUnit.NANOSECONDS);
    } catch (TimeoutException e) {
      call.cancel(true);
      return null;
    } catch (InterruptedException e) {
      call.cancel(true);
      throw e;
    } catch (ExecutionException e) {
      throw new IllegalStateException("the language model call failed", e.getCause());
    }
    if (Duration.between(started, clock.instant()).compareTo(wait) > 0) {
      return null;
    }
    return Objects.requireNonNull(outcome, "a language model returns an outcome");
  }

  private static void requireNotInterrupted() throws InterruptedException {
    if (Thread.currentThread().isInterrupted()) {
      throw new InterruptedException("interrupted while thinking");
    }
  }

  private static ErrorReason reasonFor(ModelOutcome.Kind kind) {
    return switch (kind) {
      case KEY_REFUSED -> ErrorReason.providerKeyRefused();
      case CREDIT_EXHAUSTED -> ErrorReason.providerCreditExhausted();
      case MODEL_UNAVAILABLE -> ErrorReason.providerModelUnavailable();
    };
  }

  private static void logAttempt(int seq, int attempt, String outcome, long tookMs) {
    log.info("Model attempt {} for move {}: {} in {} ms", attempt, seq, outcome, tookMs);
  }

  /** An attempt that used up budget without a move: worth a warning when every move falls back. */
  private static void warnAttempt(int seq, int attempt, String outcome, long tookMs) {
    log.warn("Model attempt {} for move {}: {} in {} ms", attempt, seq, outcome, tookMs);
  }
}
