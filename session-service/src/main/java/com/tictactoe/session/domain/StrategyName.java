package com.tictactoe.session.domain;

import java.util.Objects;

/** A strategy catalog key, such as {@code random} or {@code rule-based}. */
public record StrategyName(String value) {

  /** The strategy that asks a language model (only offered when the operator set a key). */
  public static final StrategyName MODEL = new StrategyName("model");

  public StrategyName {
    Objects.requireNonNull(value);
  }

  public boolean isModel() {
    return MODEL.equals(this);
  }

  @Override
  public String toString() {
    return value;
  }
}
