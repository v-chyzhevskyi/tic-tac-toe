package com.tictactoe.session.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class ThinkingBudgetTest {

  private final MutableClock clock = MutableClock.at("2026-01-01T00:00:00Z");

  private ThinkingBudget budget(int attempts, long thinkingSeconds, long attemptLimitSeconds) {
    return new ThinkingBudget(
        clock,
        clock.instant(),
        attempts,
        Duration.ofSeconds(thinkingSeconds),
        Duration.ofSeconds(attemptLimitSeconds));
  }

  @Test
  void aFreshBudgetAllowsTheFirstAttemptWithTheAttemptLimitAsItsWait() {
    ThinkingBudget budget = budget(3, 10, 5);

    assertThat(budget.canAttempt()).isTrue();
    assertThat(budget.attemptsUsed()).isZero();
    assertThat(budget.nextAttempt()).isEqualTo(1);
    assertThat(budget.nextWait()).isEqualTo(Duration.ofSeconds(5));
    assertThat(budget.elapsed()).isEqualTo(Duration.ZERO);
  }

  @Test
  void threeUnusableAnswersSpendTheAttempts() {
    ThinkingBudget budget = budget(3, 10, 5);

    for (int i = 0; i < 3; i++) {
      clock.advance(Duration.ofMillis(600));
      budget.onUnusable();
    }

    assertThat(budget.canAttempt()).isFalse();
    assertThat(budget.attemptsUsed()).isEqualTo(3);
    assertThat(budget.fallbackReason()).isEqualTo(FallbackReason.NO_USABLE_ANSWER);
    assertThat(budget.elapsed()).isEqualTo(Duration.ofMillis(1_800));
  }

  @Test
  void theReasonIsTheCauseOfTheLastFailedAttempt() {
    ThinkingBudget budget = budget(3, 10, 5);

    budget.onUnusable();
    budget.onUnusable();
    budget.onTemporary();

    assertThat(budget.fallbackReason()).isEqualTo(FallbackReason.PROVIDER_TEMPORARILY_UNAVAILABLE);
  }

  @Test
  void anAttemptCutAtItsLimitIsNoAnswerInTime() {
    ThinkingBudget budget = budget(3, 10, 5);

    budget.onTemporary();
    clock.advance(Duration.ofSeconds(5));
    budget.onAttemptTimedOut();

    assertThat(budget.attemptsUsed()).isEqualTo(2);
    assertThat(budget.canAttempt()).isTrue();
    assertThat(budget.fallbackReason()).isEqualTo(FallbackReason.NO_ANSWER_IN_TIME);
  }

  @Test
  void theDeadlinePassingWhileAnAnswerIsAwaitedIsNoAnswerInTime() {
    ThinkingBudget budget = budget(3, 10, 5);

    clock.advance(Duration.ofSeconds(1));
    budget.onUnusable();
    clock.advance(Duration.ofSeconds(9));
    budget.onAttemptTimedOut();

    assertThat(budget.canAttempt()).isFalse();
    assertThat(budget.attemptsUsed()).isEqualTo(2);
    assertThat(budget.fallbackReason()).isEqualTo(FallbackReason.NO_ANSWER_IN_TIME);
  }

  @Test
  void theWaitIsTheTimeLeftWhenThatIsShorterThanTheAttemptLimit() {
    ThinkingBudget budget = budget(3, 10, 5);

    clock.advance(Duration.ofSeconds(8));

    assertThat(budget.nextWait()).isEqualTo(Duration.ofSeconds(2));
    assertThat(budget.canAttempt()).isTrue();
  }

  @Test
  void pastTheDeadlineNothingMoreIsAttemptedAndTheElapsedTimeIsCapped() {
    ThinkingBudget budget = budget(3, 10, 5);
    budget.onTemporary();

    clock.advance(Duration.ofSeconds(12));

    assertThat(budget.canAttempt()).isFalse();
    assertThat(budget.nextWait()).isLessThanOrEqualTo(Duration.ZERO);
    assertThat(budget.elapsed()).isEqualTo(Duration.ofSeconds(10));
  }

  @Test
  void exactlyAtTheDeadlineNothingMoreIsAttempted() {
    ThinkingBudget budget = budget(3, 10, 5);

    clock.advance(Duration.ofSeconds(10));

    assertThat(budget.canAttempt()).isFalse();
    assertThat(budget.elapsed()).isEqualTo(Duration.ofSeconds(10));
  }

  @Test
  void theLowestConfigurationIsHonoured() {
    ThinkingBudget budget = budget(1, 1, 1);

    assertThat(budget.nextWait()).isEqualTo(Duration.ofSeconds(1));
    budget.onUnusable();

    assertThat(budget.canAttempt()).isFalse();
    assertThat(budget.attemptsUsed()).isEqualTo(1);
  }

  @Test
  void theDeadlineCountsFromWhenTheMoveWasAskedNotFromConstruction() {
    java.time.Instant askedAt = clock.instant();
    clock.advance(Duration.ofSeconds(3));

    ThinkingBudget budget =
        new ThinkingBudget(clock, askedAt, 3, Duration.ofSeconds(10), Duration.ofSeconds(5));

    assertThat(budget.elapsed()).isEqualTo(Duration.ofSeconds(3));
    assertThat(budget.nextWait()).isEqualTo(Duration.ofSeconds(5));
    clock.advance(Duration.ofSeconds(4));
    assertThat(budget.nextWait()).isEqualTo(Duration.ofSeconds(3));
  }

  @Test
  void thereIsNoFallbackReasonBeforeAnAttemptFailed() {
    assertThatThrownBy(() -> budget(3, 10, 5).fallbackReason())
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void noFailureIsCountedOnceTheAttemptsAreSpent() {
    ThinkingBudget budget = budget(1, 10, 5);
    budget.onUnusable();

    assertThatThrownBy(budget::onTemporary).isInstanceOf(IllegalStateException.class);
    assertThat(budget.attemptsUsed()).isEqualTo(1);
  }
}
