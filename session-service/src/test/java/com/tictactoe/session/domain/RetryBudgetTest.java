package com.tictactoe.session.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RetryBudgetTest {

  private static final Duration BUDGET = Duration.ofSeconds(5);
  private static final Duration INITIAL = Duration.ofMillis(100);
  private static final Duration MAX = Duration.ofSeconds(1);
  private static final Duration MAX_ATTEMPT = Duration.ofMillis(1500);

  private final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");

  private RetryBudget budget(Random random) {
    return new RetryBudget(clock, random, BUDGET, INITIAL, MAX, MAX_ATTEMPT);
  }

  /** A Random whose jitter is always zero: retries follow failures at once. */
  private static Random noJitter() {
    return new Random() {
      @Override
      public long nextLong(long bound) {
        return 0;
      }
    };
  }

  /** A Random whose jitter always picks the whole step, to see the step itself. */
  private static Random fullStep() {
    return new Random() {
      @Override
      public long nextLong(long bound) {
        return bound - 1;
      }
    };
  }

  @Test
  void theDeadlineIsTheStartOfTheFirstFailedAttemptPlusTheBudget() {
    RetryBudget budget = budget(new Random(1));
    Instant firstAttempt = clock.instant();
    clock.advance(Duration.ofMillis(300));

    budget.onFailure(firstAttempt);

    assertThat(budget.deadline()).isEqualTo(firstAttempt.plus(BUDGET));
  }

  @Test
  void backoffStartsAt100msDoublesAndIsCappedAt1s() {
    RetryBudget budget = budget(fullStep());
    List<Long> waits = new ArrayList<>();

    for (int i = 0; i < 6; i++) {
      Instant attempt = clock.instant();
      Duration wait = budget.onFailure(attempt).orElseThrow();
      waits.add(wait.toMillis());
      clock.advance(wait);
    }

    assertThat(waits).containsExactly(100L, 200L, 400L, 800L, 1000L, 1000L);
  }

  @Test
  void jitterIsUniformBetweenZeroAndTheCurrentStep() {
    RetryBudget budget = budget(new Random(42));
    for (int i = 0; i < 200; i++) {
      budget.reset();
      Duration wait = budget.onFailure(clock.instant()).orElseThrow();
      assertThat(wait).isBetween(Duration.ZERO, INITIAL);
    }
  }

  @Test
  void theFinalAttemptStartsExactlyAtTheDeadlineAndNoneAfterIt() {
    RetryBudget budget = budget(fullStep());
    Instant first = clock.instant();
    Instant deadline = first.plus(BUDGET);
    List<Instant> attemptStarts = new ArrayList<>(List.of(first));

    Optional<Duration> wait = budget.onFailure(first);
    while (wait.isPresent()) {
      clock.advance(wait.get());
      Instant attempt = clock.instant();
      attemptStarts.add(attempt);
      clock.advance(Duration.ofMillis(5)); // the attempt fails after a short while
      wait = budget.onFailure(attempt);
    }

    assertThat(attemptStarts.getLast()).isEqualTo(deadline);
    assertThat(attemptStarts).allMatch(t -> !t.isAfter(deadline));
  }

  @Test
  void attemptsThatEachRunTheirFullTimeNeverStraddleTheDeadline() {
    RetryBudget budget = budget(noJitter());
    Instant first = clock.instant();
    Instant deadline = first.plus(BUDGET);
    List<Instant> attemptStarts = new ArrayList<>(List.of(first));

    clock.advance(MAX_ATTEMPT); // every attempt times out after the longest an attempt can take
    Optional<Duration> wait = budget.onFailure(first);
    while (wait.isPresent()) {
      clock.advance(wait.get());
      Instant attempt = clock.instant();
      attemptStarts.add(attempt);
      clock.advance(MAX_ATTEMPT);
      wait = budget.onFailure(attempt);
    }

    assertThat(attemptStarts.getLast()).isEqualTo(deadline);
    assertThat(attemptStarts).allMatch(t -> !t.isAfter(deadline));
  }

  @Test
  void aFailureOfAnAttemptThatStartedAtTheDeadlineSpendsTheBudget() {
    RetryBudget budget = budget(fullStep());
    budget.onFailure(clock.instant());
    clock.set(budget.deadline());
    Instant finalAttempt = clock.instant();
    clock.advance(Duration.ofSeconds(1));

    assertThat(budget.onFailure(finalAttempt)).isEmpty();
  }

  @Test
  void aFailureNoticedAfterTheDeadlineStartsNoFurtherAttempt() {
    RetryBudget budget = budget(fullStep());
    Instant first = clock.instant();
    budget.onFailure(first);
    clock.advance(Duration.ofMillis(4900));
    Instant late = clock.instant();
    clock.advance(Duration.ofSeconds(1)); // read timeout ends past the deadline

    assertThat(budget.onFailure(late)).isEmpty();
  }

  @Test
  void aResetGivesTheNextFailureAFreshDeadlineAndStep() {
    RetryBudget budget = budget(fullStep());
    budget.onFailure(clock.instant());
    clock.advance(Duration.ofMillis(100));
    budget.onFailure(clock.instant());

    budget.reset(); // a move was confirmed
    clock.advance(Duration.ofSeconds(30));
    Instant fresh = clock.instant();

    assertThat(budget.onFailure(fresh)).contains(INITIAL);
    assertThat(budget.deadline()).isEqualTo(fresh.plus(BUDGET));
  }
}
