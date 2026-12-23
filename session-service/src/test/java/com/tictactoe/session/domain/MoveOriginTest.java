package com.tictactoe.session.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class MoveOriginTest {

  @Test
  void aStrategyOriginHasNoAttemptsTimeOrReason() {
    MoveOrigin origin = MoveOrigin.strategy();

    assertThat(origin.kind()).isEqualTo(MoveOrigin.Kind.STRATEGY);
    assertThat(origin.attempts()).isNull();
    assertThat(origin.thinkingTime()).isNull();
    assertThat(origin.fallbackReason()).isNull();
  }

  @Test
  void aModelOriginCarriesAttemptsAndThinkingTime() {
    MoveOrigin origin = MoveOrigin.model(2, Duration.ofMillis(1_500));

    assertThat(origin.kind()).isEqualTo(MoveOrigin.Kind.MODEL);
    assertThat(origin.attempts()).isEqualTo(2);
    assertThat(origin.thinkingTime()).isEqualTo(Duration.ofMillis(1_500));
    assertThat(origin.fallbackReason()).isNull();
  }

  @Test
  void aFallbackOriginCarriesItsReason() {
    MoveOrigin origin =
        MoveOrigin.fallback(3, Duration.ofSeconds(10), FallbackReason.NO_ANSWER_IN_TIME);

    assertThat(origin.kind()).isEqualTo(MoveOrigin.Kind.FALLBACK);
    assertThat(origin.attempts()).isEqualTo(3);
    assertThat(origin.thinkingTime()).isEqualTo(Duration.ofSeconds(10));
    assertThat(origin.fallbackReason()).isEqualTo(FallbackReason.NO_ANSWER_IN_TIME);
  }

  @Test
  void aStrategyOriginWithAttemptsTimeOrReasonIsRefused() {
    assertThatThrownBy(() -> new MoveOrigin(MoveOrigin.Kind.STRATEGY, 1, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new MoveOrigin(MoveOrigin.Kind.STRATEGY, null, Duration.ZERO, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new MoveOrigin(MoveOrigin.Kind.STRATEGY, null, null, FallbackReason.NO_USABLE_ANSWER))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aModelOriginWithAFallbackReasonOrMissingValuesIsRefused() {
    assertThatThrownBy(() ->
            new MoveOrigin(
                MoveOrigin.Kind.MODEL, 1, Duration.ZERO, FallbackReason.NO_USABLE_ANSWER))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new MoveOrigin(MoveOrigin.Kind.MODEL, null, Duration.ZERO, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new MoveOrigin(MoveOrigin.Kind.MODEL, 1, null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aFallbackOriginWithoutAReasonIsRefused() {
    assertThatThrownBy(() -> new MoveOrigin(MoveOrigin.Kind.FALLBACK, 1, Duration.ZERO, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void attemptsOutsideOneToThreeAreRefused() {
    assertThatThrownBy(() -> MoveOrigin.model(0, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MoveOrigin.model(4, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MoveOrigin.fallback(0, Duration.ZERO, FallbackReason.NO_USABLE_ANSWER))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aThinkingTimeBelowZeroOrAboveTenSecondsIsRefused() {
    assertThatThrownBy(() -> MoveOrigin.model(1, Duration.ofMillis(-1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MoveOrigin.model(1, Duration.ofMillis(10_001)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(MoveOrigin.model(1, Duration.ofSeconds(10)).thinkingTime())
        .isEqualTo(Duration.ofSeconds(10));
    assertThat(MoveOrigin.model(1, Duration.ZERO).thinkingTime()).isEqualTo(Duration.ZERO);
  }

  @Test
  void theThinkingTimeIsTruncatedToMilliseconds() {
    MoveOrigin origin = MoveOrigin.model(1, Duration.ofNanos(1_234_567_891));

    assertThat(origin.thinkingTime()).isEqualTo(Duration.ofMillis(1_234));
  }

  @Test
  void aThinkingTimeJustAboveTenSecondsTruncatesToTheCap() {
    MoveOrigin origin = MoveOrigin.model(1, Duration.ofSeconds(10).plusNanos(999_999));

    assertThat(origin.thinkingTime()).isEqualTo(Duration.ofSeconds(10));
  }

  @Test
  void eachFallbackReasonHasPlainWording() {
    assertThat(FallbackReason.NO_USABLE_ANSWER.wording()).isEqualTo("no usable answer");
    assertThat(FallbackReason.NO_ANSWER_IN_TIME.wording()).isEqualTo("no answer in time");
    assertThat(FallbackReason.PROVIDER_TEMPORARILY_UNAVAILABLE.wording())
        .isEqualTo("the model provider was temporarily unavailable");
  }
}
