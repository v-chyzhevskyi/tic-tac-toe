package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.LanguageModelName;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Catalogs as config builds them: random and rule-based, with or without model strategies. */
public final class CatalogFixtures {

  public static final LanguageModelName MODEL_A = new LanguageModelName("test/model-a");
  public static final LanguageModelName MODEL_B = new LanguageModelName("test/model-b");

  private CatalogFixtures() {}

  public static Map<String, Strategy> base(Random random) {
    Map<String, Strategy> base = new LinkedHashMap<>();
    base.put("random", new RandomStrategy(random));
    base.put("rule-based", new RuleBasedStrategy());
    return base;
  }

  /** No key: the model strategy is unavailable. */
  public static StrategyCatalog withoutModels(Random random) {
    return new StrategyCatalog(base(random), ModelAvailability.noKey());
  }

  /** A key: test/model-a (the default) and test/model-b, each with its own strategy. */
  public static StrategyCatalog withModels(Random random, Strategy modelA, Strategy modelB) {
    Map<LanguageModelName, Strategy> offered = new LinkedHashMap<>();
    offered.put(MODEL_A, modelA);
    offered.put(MODEL_B, modelB);
    return new StrategyCatalog(base(random), ModelAvailability.offering(offered, MODEL_A));
  }
}
