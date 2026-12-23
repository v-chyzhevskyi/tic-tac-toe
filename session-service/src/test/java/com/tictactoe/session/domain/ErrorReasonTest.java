package com.tictactoe.session.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import org.junit.jupiter.api.Test;

class ErrorReasonTest {

  @Test
  void eachProviderAndStrategyKindHasItsFixedMessageAndNoRule() {
    List<ErrorReason> reasons =
        List.of(
            ErrorReasonFixtures.keyRefused(),
            ErrorReasonFixtures.creditExhausted(),
            ErrorReasonFixtures.modelUnavailable(),
            ErrorReasonFixtures.providerFailed(),
            ErrorReasonFixtures.strategyFailed());

    assertThat(reasons)
        .extracting(ErrorReason::kind, ErrorReason::message, ErrorReason::rule)
        .containsExactly(
            tuple(
                ErrorReason.Kind.PROVIDER_KEY_REFUSED, "The model provider refused the key.", null),
            tuple(
                ErrorReason.Kind.PROVIDER_CREDIT_EXHAUSTED,
                "The model provider credit is exhausted.",
                null),
            tuple(
                ErrorReason.Kind.PROVIDER_MODEL_UNAVAILABLE,
                "The chosen language model is not available to this key.",
                null),
            tuple(
                ErrorReason.Kind.PROVIDER_FAILED, "The model provider failed unexpectedly.", null),
            tuple(ErrorReason.Kind.STRATEGY_FAILED, "The model strategy failed.", null));
  }

  @Test
  void noProviderOrStrategyReasonNamesTheEngine() {
    assertThat(
            List.of(
                ErrorReasonFixtures.keyRefused(),
                ErrorReasonFixtures.creditExhausted(),
                ErrorReasonFixtures.modelUnavailable(),
                ErrorReasonFixtures.providerFailed(),
                ErrorReasonFixtures.strategyFailed()))
        .extracting(ErrorReason::message)
        .allSatisfy(message -> assertThat(message).doesNotContainIgnoringCase("engine"));
  }
}
