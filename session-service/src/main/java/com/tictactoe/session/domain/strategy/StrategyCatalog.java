package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.UnknownStrategyException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** The allow-list of offered strategies, in display order. Exact-name match only. */
public final class StrategyCatalog {

  private final Map<String, Strategy> strategies = new LinkedHashMap<>();

  public StrategyCatalog(Random random) {
    strategies.put("random", new RandomStrategy(random));
    strategies.put("rule-based", new RuleBasedStrategy());
  }

  /** The given strategies under their names, in the map's order. */
  public StrategyCatalog(Map<String, Strategy> strategies) {
    this.strategies.putAll(strategies);
  }

  public List<String> names() {
    return List.copyOf(strategies.keySet());
  }

  /**
   * The name as a {@link StrategyName}, or {@link UnknownStrategyException} with the offered list.
   */
  public StrategyName validate(String name) {
    if (name == null || !strategies.containsKey(name)) {
      throw new UnknownStrategyException(names());
    }
    return new StrategyName(name);
  }

  public Strategy resolve(StrategyName name) {
    Strategy strategy = strategies.get(name.value());
    if (strategy == null) {
      throw new UnknownStrategyException(names());
    }
    return strategy;
  }
}
