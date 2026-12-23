package com.tictactoe.session.domain.strategy;

import static com.tictactoe.session.domain.strategy.CatalogFixtures.MODEL_A;
import static com.tictactoe.session.domain.strategy.CatalogFixtures.MODEL_B;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.LanguageModelNotAllowedException;
import com.tictactoe.session.domain.LanguageModelNotOfferedException;
import com.tictactoe.session.domain.ModelUnavailableException;
import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.UnknownStrategyException;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class StrategyCatalogTest {

  private final Strategy modelA =
      (board, me) -> new ProposedMove(board.emptyCells().getFirst(), MoveOrigin.strategy());
  private final Strategy modelB =
      (board, me) -> new ProposedMove(board.emptyCells().getLast(), MoveOrigin.strategy());
  private final StrategyCatalog noKey = CatalogFixtures.withoutModels(new Random(1));
  private final StrategyCatalog withKey = CatalogFixtures.withModels(new Random(1), modelA, modelB);

  @Test
  void withoutAKeyOffersRandomAndRuleBasedInOrder() {
    assertThat(noKey.names()).containsExactly("random", "rule-based");
    assertThat(noKey.modelAvailability().isAvailable()).isFalse();
    assertThat(noKey.modelAvailability().unavailableReason())
        .isEqualTo("No model provider key is configured.");
    assertThat(noKey.modelAvailability().offered()).isEmpty();
    assertThat(noKey.modelAvailability().defaultModel()).isNull();
  }

  @Test
  void withAKeyAlsoOffersTheModelStrategyAndItsLanguageModels() {
    assertThat(withKey.names()).containsExactly("random", "rule-based", "model");
    assertThat(withKey.modelAvailability().isAvailable()).isTrue();
    assertThat(withKey.modelAvailability().unavailableReason()).isNull();
    assertThat(withKey.modelAvailability().offered()).containsExactly(MODEL_A, MODEL_B);
    assertThat(withKey.modelAvailability().defaultModel()).isEqualTo(MODEL_A);
  }

  @Test
  void resolvesOfferedNames() {
    assertThat(noKey.resolve(new StrategyName("random"), null)).isInstanceOf(RandomStrategy.class);
    assertThat(noKey.resolve(new StrategyName("rule-based"), null))
        .isInstanceOf(RuleBasedStrategy.class);
    assertThat(noKey.validate("rule-based")).isEqualTo(new StrategyName("rule-based"));
  }

  @Test
  void eachLanguageModelResolvesToItsOwnStrategy() {
    assertThat(withKey.resolve(StrategyName.MODEL, MODEL_A)).isSameAs(modelA);
    assertThat(withKey.resolve(StrategyName.MODEL, MODEL_B)).isSameAs(modelB);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"Random", " random", "", "minimax", "rule_based", "Model"})
  void refusesAnyOtherNameWithTheOfferedList(String name) {
    assertThatThrownBy(() -> noKey.validate(name))
        .isInstanceOfSatisfying(
            UnknownStrategyException.class,
            e -> {
              assertThat(e.availableStrategies()).containsExactly("random", "rule-based");
              assertThat(e.getMessage())
                  .isEqualTo(
                      "That strategy is not offered. Available strategies: random, rule-based.");
            });
    assertThatThrownBy(() -> withKey.validate(name))
        .isInstanceOfSatisfying(
            UnknownStrategyException.class,
            e ->
                assertThat(e.availableStrategies())
                    .containsExactly("random", "rule-based", "model"));
  }

  @Test
  void theModelStrategyWithoutAKeyIsUnavailableNotUnknown() {
    assertThatThrownBy(() -> noKey.validate("model"))
        .isInstanceOf(ModelUnavailableException.class)
        .hasMessage("No model provider key is configured.");
    assertThat(withKey.validate("model")).isEqualTo(StrategyName.MODEL);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"test/model-z", "TEST/MODEL-A", "test/model-a ", ""})
  void aMissingOrUnofferedLanguageModelIsRefusedWithTheOfferedListAndNeverDefaulted(String name) {
    assertThatThrownBy(() -> withKey.validateLanguageModel(StrategyName.MODEL, name))
        .isInstanceOfSatisfying(
            LanguageModelNotOfferedException.class,
            e -> {
              assertThat(e.availableLanguageModels())
                  .containsExactly("test/model-a", "test/model-b");
              assertThat(e.getMessage())
                  .isEqualTo(
                      "Choose an offered language model for each model player. Offered:"
                          + " test/model-a, test/model-b.");
            });
  }

  @Test
  void anOfferedLanguageModelIsAccepted() {
    assertThat(withKey.validateLanguageModel(StrategyName.MODEL, "test/model-b"))
        .isEqualTo(MODEL_B);
  }

  @Test
  void aLanguageModelForAnotherStrategyIsRefused() {
    assertThatThrownBy(
            () -> withKey.requireNoLanguageModel(new StrategyName("random"), "test/model-a"))
        .isInstanceOf(LanguageModelNotAllowedException.class)
        .hasMessage("A language model can be chosen only with the model strategy.");
    withKey.requireNoLanguageModel(new StrategyName("random"), null);
    withKey.requireNoLanguageModel(StrategyName.MODEL, "test/model-a");
  }

  @Test
  void aModelStrategyCanBeResolvedOnlyForAnOfferedModel() {
    assertThatThrownBy(() -> withKey.resolve(StrategyName.MODEL, new LanguageModelName("x/y")))
        .isInstanceOf(LanguageModelNotOfferedException.class);
    assertThatThrownBy(() -> noKey.resolve(StrategyName.MODEL, MODEL_A))
        .isInstanceOf(ModelUnavailableException.class);
  }
}
