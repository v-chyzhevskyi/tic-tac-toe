package com.tictactoe.session.domain;

import java.util.Objects;

/** A strategy catalog key, such as {@code random} or {@code rule-based}. */
public record StrategyName(String value) {

  public StrategyName {
    Objects.requireNonNull(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
