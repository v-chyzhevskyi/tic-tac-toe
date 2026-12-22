package com.tictactoe.session.domain;

import java.util.List;

/** A strategy outside the catalog was asked for (AC-02). Carries the offered list. */
public final class UnknownStrategyException extends RuntimeException {

  private final List<String> availableStrategies;

  public UnknownStrategyException(List<String> availableStrategies) {
    super(
        "That strategy is not offered. Available strategies: "
            + String.join(", ", availableStrategies)
            + ".",
        null,
        false,
        false);
    this.availableStrategies = List.copyOf(availableStrategies);
  }

  public List<String> availableStrategies() {
    return availableStrategies;
  }
}
