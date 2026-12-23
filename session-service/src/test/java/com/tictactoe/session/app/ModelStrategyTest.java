package com.tictactoe.session.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.FallbackReason;
import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.ThinkingBudget;
import com.tictactoe.session.domain.strategy.ProposedMove;
import com.tictactoe.session.domain.strategy.RandomStrategy;
import com.tictactoe.session.domain.strategy.StrategyFailure;
import java.time.Clock;
import java.time.Duration;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ModelStrategyTest {

  static final LanguageModelName MODEL_A = new LanguageModelName("test/model-a");
  static final Board CENTRE_TAKEN = Board.empty().with(new Cell(1, 1), Player.X);

  final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");
  final FakeLanguageModel fake = new FakeLanguageModel(clock);

  /** A synchronous executor: the call runs on the choosing thread, so no real waiting. */
  ModelStrategy strategy() {
    return strategy(clock, Runnable::run, Duration.ofSeconds(10), Duration.ofSeconds(5));
  }

  ModelStrategy strategy(
      Clock clock, java.util.concurrent.Executor executor, Duration thinking, Duration limit) {
    return new ModelStrategy(
        MODEL_A,
        fake,
        clock,
        executor,
        new Random(7),
        askedAt -> new ThinkingBudget(clock, askedAt, 3, thinking, limit));
  }

  @Test
  void aUsableFirstAnswerIsTheModelsMove() throws Exception {
    fake.answers("{\"cell\": 1}", Duration.ofMillis(1_200));

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(move.cell()).isEqualTo(new Cell(0, 0));
    assertThat(move.origin()).isEqualTo(MoveOrigin.model(1, Duration.ofMillis(1_200)));
    assertThat(fake.calls).hasSize(1);
    assertThat(fake.calls.getFirst().prompt().lastUnusableReason()).isNull();
  }

  @Test
  void anUnusableAnswerIsAskedAgainWithTheReason() throws Exception {
    fake.answers("{\"cell\": 5}").answers("{\"cell\": 9}");

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(move.cell()).isEqualTo(new Cell(2, 2));
    assertThat(move.origin()).isEqualTo(MoveOrigin.model(2, Duration.ofMillis(600)));
    assertThat(fake.calls.get(1).prompt().lastUnusableReason())
        .isEqualTo("cell 5 is already taken");
    assertThat(fake.calls.get(1).prompt().user()).contains("cell 5 is already taken");
  }

  @Test
  void threeUnusableAnswersFallBack() throws Exception {
    fake.answers("I pick 3").answers("{\"cell\": 10}").answers("{\"cell\": 5}");

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(CENTRE_TAKEN.emptyCells()).contains(move.cell());
    assertThat(move.origin())
        .isEqualTo(MoveOrigin.fallback(3, Duration.ofMillis(900), FallbackReason.NO_USABLE_ANSWER));
    assertThat(fake.calls).hasSize(3);
  }

  @Test
  void theFallbackCellIsTheRandomStrategysPickForTheSameSeed() throws Exception {
    Board board = CENTRE_TAKEN.with(new Cell(0, 0), Player.O).with(new Cell(2, 2), Player.X);
    for (int seed = 0; seed < 20; seed++) {
      FakeLanguageModel unusable = new FakeLanguageModel(clock);
      unusable.answers("no").answers("no").answers("no");
      int s = seed;
      ModelStrategy strategy =
          new ModelStrategy(
              MODEL_A,
              unusable,
              clock,
              Runnable::run,
              new Random(s),
              askedAt ->
                  new ThinkingBudget(
                      clock, askedAt, 3, Duration.ofSeconds(10), Duration.ofSeconds(5)));

      Cell fallback = strategy.choose(board, Player.O).cell();

      assertThat(fallback)
          .as("seed %d", s)
          .isEqualTo(new RandomStrategy(new Random(s)).choose(board, Player.O).cell());
    }
  }

  @Test
  void aTemporaryFailureUsesOneAttemptAndTheNextIsAskedAtOnce() throws Exception {
    fake.then(new ModelOutcome.Temporary(ModelOutcome.Cause.RATE_LIMITED)).answers("{\"cell\": 1}");

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(move.origin()).isEqualTo(MoveOrigin.model(2, Duration.ofMillis(400)));
  }

  @Test
  void onlyTemporaryFailuresFallBackNamingTheProvider() throws Exception {
    fake.then(new ModelOutcome.Temporary(ModelOutcome.Cause.SERVER_ERROR))
        .then(new ModelOutcome.Temporary(ModelOutcome.Cause.NO_CONNECTION))
        .then(new ModelOutcome.Temporary(ModelOutcome.Cause.OVERLOADED));

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(move.origin().fallbackReason())
        .isEqualTo(FallbackReason.PROVIDER_TEMPORARILY_UNAVAILABLE);
  }

  @Test
  void anAnswerLaterThanTheAttemptLimitIsNeverRead() throws Exception {
    fake.answers("{\"cell\": 1}", Duration.ofMillis(5_001)).answers("{\"cell\": 9}");

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(move.cell()).isEqualTo(new Cell(2, 2));
    assertThat(move.origin().attempts()).isEqualTo(2);
  }

  @Test
  void aProviderTimeoutIsNoAnswerInTime() throws Exception {
    fake.then(new ModelOutcome.Temporary(ModelOutcome.Cause.TIMED_OUT))
        .answers("{\"cell\": 5}")
        .then(new ModelOutcome.Temporary(ModelOutcome.Cause.TIMED_OUT));

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(move.origin().fallbackReason()).isEqualTo(FallbackReason.NO_ANSWER_IN_TIME);
  }

  @Test
  void theDeadlinePassingWhileAwaitingFallsBackWithTheWholeBudget() throws Exception {
    fake.answers("nope", Duration.ofSeconds(1))
        .answers("nope", Duration.ofSeconds(5))
        .answers("{\"cell\": 1}", Duration.ofMillis(4_001));

    ProposedMove move = strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(move.origin())
        .isEqualTo(
            MoveOrigin.fallback(3, Duration.ofSeconds(10), FallbackReason.NO_ANSWER_IN_TIME));
  }

  @Test
  void aBlockedCallIsCutAtTheAttemptLimitInRealTime() throws Exception {
    ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
    FakeLanguageModel real = new FakeLanguageModel(clock);
    real.blocks().blocks().blocks();
    ModelStrategy strategy =
        new ModelStrategy(
            MODEL_A,
            real,
            Clock.systemUTC(),
            pool,
            new Random(7),
            askedAt ->
                new ThinkingBudget(
                    Clock.systemUTC(), askedAt, 3, Duration.ofMillis(400), Duration.ofMillis(50)));

    ProposedMove move = strategy.choose(CENTRE_TAKEN, Player.O);

    assertThat(move.origin().kind()).isEqualTo(MoveOrigin.Kind.FALLBACK);
    assertThat(move.origin().fallbackReason()).isEqualTo(FallbackReason.NO_ANSWER_IN_TIME);
    assertThat(move.origin().attempts()).isEqualTo(3);
    assertThat(move.origin().thinkingTime()).isLessThan(Duration.ofMillis(400));
    pool.shutdown();
    assertThat(pool.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
    assertThat(real.interrupted).isTrue();
  }

  @Test
  void aPermanentRefusalEndsTheSessionWithItsReasonAndNoFallback() {
    fake.answers("nope").then(new ModelOutcome.Permanent(ModelOutcome.Kind.KEY_REFUSED));

    assertThatThrownBy(() -> strategy().choose(CENTRE_TAKEN, Player.O))
        .isInstanceOfSatisfying(
            StrategyFailure.class,
            f -> assertThat(f.reason()).isEqualTo(ErrorReason.providerKeyRefused()));
    assertThat(fake.calls).hasSize(2);
  }

  @Test
  void eachPermanentKindHasItsOwnReason() {
    assertFailsWith(
        new ModelOutcome.Permanent(ModelOutcome.Kind.CREDIT_EXHAUSTED),
        ErrorReason.providerCreditExhausted());
    assertFailsWith(
        new ModelOutcome.Permanent(ModelOutcome.Kind.MODEL_UNAVAILABLE),
        ErrorReason.providerModelUnavailable());
    assertFailsWith(new ModelOutcome.Unexpected(), ErrorReason.providerFailed());
  }

  @Test
  void aFaultInOurOwnCodeIsAModelStrategyFailure() {
    fake.throwsUnexpectedly();

    assertThatThrownBy(() -> strategy().choose(CENTRE_TAKEN, Player.O))
        .isInstanceOfSatisfying(
            StrategyFailure.class,
            f -> assertThat(f.reason()).isEqualTo(ErrorReason.strategyFailed()));
  }

  @Test
  void anInterruptWhileAwaitingCancelsTheCallWithNoFallback() throws Exception {
    ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
    FakeLanguageModel real = new FakeLanguageModel(clock);
    real.blocks();
    ModelStrategy strategy =
        new ModelStrategy(
            MODEL_A,
            real,
            clock,
            pool,
            new Random(7),
            askedAt ->
                new ThinkingBudget(
                    clock, askedAt, 3, Duration.ofSeconds(10), Duration.ofSeconds(5)));
    CompletableFuture<Throwable> outcome = new CompletableFuture<>();
    Thread chooser =
        Thread.ofVirtual()
            .start(() -> {
              try {
                strategy.choose(CENTRE_TAKEN, Player.O);
                outcome.complete(null);
              } catch (Throwable t) {
                outcome.complete(t);
              }
            });
    assertThat(real.blocked.await(2, TimeUnit.SECONDS)).isTrue();

    chooser.interrupt();

    assertThat(outcome.get(2, TimeUnit.SECONDS)).isInstanceOf(InterruptedException.class);
    pool.shutdown();
    assertThat(pool.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
    assertThat(real.interrupted).isTrue();
    assertThat(real.calls).hasSize(1);
  }

  @Test
  void anInterruptWinsOverACallTheShutDownHelperExecutorRejects() {
    java.util.concurrent.Executor shutDown =
        call -> {
          Thread.currentThread().interrupt(); // the shutdown interrupt lands after the check
          throw new java.util.concurrent.RejectedExecutionException("executor shut down");
        };
    try {
      assertThatThrownBy(() ->
              strategy(clock, shutDown, Duration.ofSeconds(10), Duration.ofSeconds(5))
                  .choose(CENTRE_TAKEN, Player.O))
          .isInstanceOf(InterruptedException.class);
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void aRejectedCallWithNoInterruptIsAModelStrategyFailure() {
    java.util.concurrent.Executor rejecting =
        call -> {
          throw new java.util.concurrent.RejectedExecutionException("executor full");
        };

    assertThatThrownBy(() ->
            strategy(clock, rejecting, Duration.ofSeconds(10), Duration.ofSeconds(5))
                .choose(CENTRE_TAKEN, Player.O))
        .isInstanceOfSatisfying(
            StrategyFailure.class,
            f -> assertThat(f.reason()).isEqualTo(ErrorReason.strategyFailed()));
  }

  @Test
  void theCallOnTheHelperThreadLogsWithTheCallersSessionAndGameThenClearsThem() throws Exception {
    ExecutorService helper = Executors.newSingleThreadExecutor();
    java.util.Map<String, String> seen = new java.util.concurrent.ConcurrentHashMap<>();
    LanguageModel recording =
        (model, prompt) -> {
          java.util.Map<String, String> mdc = org.slf4j.MDC.getCopyOfContextMap();
          if (mdc != null) {
            seen.putAll(mdc);
          }
          return new ModelOutcome.Answer("{\"cell\": 1}");
        };
    ModelStrategy strategy =
        new ModelStrategy(
            MODEL_A,
            recording,
            Clock.systemUTC(),
            helper,
            new Random(7),
            askedAt ->
                new ThinkingBudget(
                    Clock.systemUTC(), askedAt, 3, Duration.ofSeconds(10), Duration.ofSeconds(5)));
    org.slf4j.MDC.put("sessionId", "s-1");
    org.slf4j.MDC.put("gameId", "g-1");
    try {
      strategy.choose(CENTRE_TAKEN, Player.O);
    } finally {
      org.slf4j.MDC.clear();
    }

    assertThat(seen).containsEntry("sessionId", "s-1").containsEntry("gameId", "g-1");
    java.util.Map<String, String> after =
        helper.submit(() -> org.slf4j.MDC.getCopyOfContextMap()).get(2, TimeUnit.SECONDS);
    assertThat(after == null ? java.util.Map.of() : after).isEmpty();
    helper.shutdown();
  }

  @Test
  void anInterruptAtTheEndOfTheBudgetStillWinsOverTheFallback() {
    fake.answers("nope").answers("nope").answers("nope");
    Thread.currentThread().interrupt();
    try {
      assertThatThrownBy(() -> strategy().choose(CENTRE_TAKEN, Player.O))
          .isInstanceOf(InterruptedException.class);
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void itAsksOnlyItsOwnLanguageModel() throws Exception {
    fake.answers("x").answers("{\"cell\": 2}");

    strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(fake.calls).extracting(FakeLanguageModel.Call::model).containsOnly(MODEL_A);
  }

  @Test
  void neverMoreCallsThanAttempts() throws Exception {
    fake.answers("a").answers("b").answers("c").answers("{\"cell\": 1}");

    strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(fake.calls).hasSize(3);
  }

  @Test
  void theLogNamesOutcomesButNeverThePromptOrTheAnswer(CapturedOutput output) throws Exception {
    fake.answers("SECRET-ANSWER-TEXT 7").answers("{\"cell\": 1}");

    strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(output.getAll())
        .contains("Model attempt 1")
        .doesNotContain("SECRET-ANSWER-TEXT")
        .doesNotContain("Empty cells")
        .doesNotContain("not a JSON object");
  }

  @Test
  void anUnusableAnswerAndAFallbackAreWarnings(CapturedOutput output) throws Exception {
    fake.answers("a").answers("b").answers("c");

    strategy().choose(CENTRE_TAKEN, Player.O);

    assertThat(output.getAll().lines().filter(l -> l.contains("unusable answer")))
        .hasSize(3)
        .allMatch(l -> l.contains("WARN"));
    assertThat(output.getAll().lines().filter(l -> l.contains("fell back")))
        .singleElement()
        .matches(l -> l.contains("WARN"));
  }

  @Test
  void atDebugAnUnusableAnswerNamesItsReasonButNeverTheAnswer(CapturedOutput output)
      throws Exception {
    fake.answers("SECRET-ANSWER-TEXT 7").answers("{\"cell\": 1}");
    Logger logger = (Logger) LoggerFactory.getLogger(ModelStrategy.class);
    Level before = logger.getLevel();
    logger.setLevel(Level.DEBUG);
    try {
      strategy().choose(CENTRE_TAKEN, Player.O);
    } finally {
      logger.setLevel(before);
    }

    assertThat(output.getAll()).contains("not a JSON object").doesNotContain("SECRET-ANSWER-TEXT");
  }

  @Test
  void thePromptNumbersTheCellsAndNamesThePlayerAndTheEmptyCells() {
    ModelPrompt prompt = new ModelPrompt(CENTRE_TAKEN, Player.O, null);

    assertThat(prompt.user())
        .contains("1 | 2 | 3")
        .contains("4 | X | 6")
        .contains("7 | 8 | 9")
        .contains("You are O.")
        .contains("Empty cells: 1, 2, 3, 4, 6, 7, 8, 9")
        .doesNotContain("unusable");
    assertThat(prompt.system()).contains("{\"cell\": n}");
  }

  private void assertFailsWith(ModelOutcome outcome, ErrorReason reason) {
    FakeLanguageModel model = new FakeLanguageModel(clock);
    model.then(outcome);
    ModelStrategy strategy =
        new ModelStrategy(
            MODEL_A,
            model,
            clock,
            Runnable::run,
            new Random(7),
            askedAt ->
                new ThinkingBudget(
                    clock, askedAt, 3, Duration.ofSeconds(10), Duration.ofSeconds(5)));
    assertThatThrownBy(() -> strategy.choose(CENTRE_TAKEN, Player.O))
        .isInstanceOfSatisfying(
            StrategyFailure.class, f -> assertThat(f.reason()).isEqualTo(reason));
  }
}
