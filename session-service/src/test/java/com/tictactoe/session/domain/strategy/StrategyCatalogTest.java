package com.tictactoe.session.domain.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.UnknownStrategyException;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class StrategyCatalogTest {

  private final StrategyCatalog catalog = new StrategyCatalog(new Random(1));

  @Test
  void offersRandomAndRuleBasedInOrder() {
    assertThat(catalog.names()).containsExactly("random", "rule-based");
  }

  @Test
  void resolvesOfferedNames() {
    assertThat(catalog.resolve(new StrategyName("random"))).isInstanceOf(RandomStrategy.class);
    assertThat(catalog.resolve(new StrategyName("rule-based")))
        .isInstanceOf(RuleBasedStrategy.class);
    assertThat(catalog.validate("rule-based")).isEqualTo(new StrategyName("rule-based"));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"Random", " random", "", "minimax", "rule_based"})
  void refusesAnyOtherNameWithTheOfferedList(String name) {
    assertThatThrownBy(() -> catalog.validate(name))
        .isInstanceOfSatisfying(
            UnknownStrategyException.class,
            e -> {
              assertThat(e.availableStrategies()).containsExactly("random", "rule-based");
              assertThat(e.getMessage())
                  .isEqualTo(
                      "That strategy is not offered. Available strategies: random, rule-based.");
            });
  }
}
