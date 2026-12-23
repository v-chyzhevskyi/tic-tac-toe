package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.LanguageModelNotAllowedException;
import com.tictactoe.session.domain.ModelUnavailableException;
import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.UnknownStrategyException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The allow-list of offered strategies, in display order, exact-name match only. The strategies are
 * built by configuration and handed in (sad §5): the base ones (random, rule-based) and, only with
 * a key, the model strategy with one strategy per offered language model.
 */
public final class StrategyCatalog {

  private final Map<String, Strategy> base;
  private final ModelAvailability models;

  public StrategyCatalog(Map<String, Strategy> base, ModelAvailability models) {
    if (base.containsKey(StrategyName.MODEL.value())) {
      throw new IllegalArgumentException("the model strategy comes from the model availability");
    }
    this.base = new LinkedHashMap<>(base);
    this.models = models;
  }

  /** The offered strategy names: the base ones, then {@code model} when a key is configured. */
  public List<String> names() {
    List<String> names = new ArrayList<>(base.keySet());
    if (models.isAvailable()) {
      names.add(StrategyName.MODEL.value());
    }
    return List.copyOf(names);
  }

  public ModelAvailability modelAvailability() {
    return models;
  }

  /**
   * The name as a {@link StrategyName}. The model strategy without a key is {@link
   * ModelUnavailableException}; any other name not offered is {@link UnknownStrategyException} with
   * the offered list.
   */
  public StrategyName validate(String name) {
    if (StrategyName.MODEL.value().equals(name) && !models.isAvailable()) {
      throw new ModelUnavailableException();
    }
    if (name == null || !names().contains(name)) {
      throw new UnknownStrategyException(names());
    }
    return new StrategyName(name);
  }

  /** Whether {@code name} asks for the model strategy while no key is configured. */
  public boolean isUnavailableModel(String name) {
    return StrategyName.MODEL.value().equals(name) && !models.isAvailable();
  }

  /**
   * For the model strategy: the offered language model named exactly {@code languageModel}, never
   * the default for a missing one ({@link
   * com.tictactoe.session.domain.LanguageModelNotOfferedException}). For any other strategy: null.
   */
  public LanguageModelName validateLanguageModel(StrategyName strategy, String languageModel) {
    return strategy.isModel() ? models.offeredModel(languageModel) : null;
  }

  /** A language model may only be named with the model strategy (AC-03). */
  public void requireNoLanguageModel(StrategyName strategy, String languageModel) {
    if (!strategy.isModel() && languageModel != null) {
      throw new LanguageModelNotAllowedException();
    }
  }

  /** The strategy a player uses: for the model strategy, the one asking its own language model. */
  public Strategy resolve(StrategyName name, LanguageModelName languageModel) {
    if (name.isModel()) {
      return models.strategyFor(languageModel);
    }
    Strategy strategy = base.get(name.value());
    if (strategy == null) {
      throw new UnknownStrategyException(names());
    }
    return strategy;
  }
}
