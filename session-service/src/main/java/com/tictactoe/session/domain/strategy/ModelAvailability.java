package com.tictactoe.session.domain.strategy;

import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.LanguageModelNotOfferedException;
import com.tictactoe.session.domain.ModelUnavailableException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Whether the model strategy is offered: with no key it is unavailable with a reason (AC-13); with
 * a key, the operator's language models in display order, the default, and one strategy per offered
 * model, so the provider is only ever asked for an offered model (AC-15).
 */
public final class ModelAvailability {

  private final String unavailableReason;
  private final Map<LanguageModelName, Strategy> strategies;
  private final LanguageModelName defaultModel;

  private ModelAvailability(
      String unavailableReason,
      Map<LanguageModelName, Strategy> strategies,
      LanguageModelName defaultModel) {
    this.unavailableReason = unavailableReason;
    this.strategies = strategies;
    this.defaultModel = defaultModel;
  }

  /** No model provider key is configured. */
  public static ModelAvailability noKey() {
    return new ModelAvailability(ModelUnavailableException.NO_KEY, Map.of(), null);
  }

  /** One strategy per offered language model, in display order, with the default among them. */
  public static ModelAvailability offering(
      Map<LanguageModelName, Strategy> strategies, LanguageModelName defaultModel) {
    if (strategies.isEmpty() || !strategies.containsKey(defaultModel)) {
      throw new IllegalArgumentException("the default is one of the offered language models");
    }
    return new ModelAvailability(
        null, java.util.Collections.unmodifiableMap(new LinkedHashMap<>(strategies)), defaultModel);
  }

  public boolean isAvailable() {
    return unavailableReason == null;
  }

  /** Why the model strategy is unavailable, or null when it is available. */
  public String unavailableReason() {
    return unavailableReason;
  }

  /** The offered language models in the operator's order; empty when unavailable. */
  public List<LanguageModelName> offered() {
    return List.copyOf(strategies.keySet());
  }

  /** The default language model, or null when unavailable. */
  public LanguageModelName defaultModel() {
    return defaultModel;
  }

  /** The offered model named exactly {@code name}, or a refusal with the offered list. */
  LanguageModelName offeredModel(String name) {
    LanguageModelName model = name == null || name.isBlank() ? null : new LanguageModelName(name);
    if (model == null || !strategies.containsKey(model)) {
      throw notOffered();
    }
    return model;
  }

  Strategy strategyFor(LanguageModelName model) {
    if (!isAvailable()) {
      throw new ModelUnavailableException();
    }
    Strategy strategy = strategies.get(Objects.requireNonNull(model));
    if (strategy == null) {
      throw notOffered();
    }
    return strategy;
  }

  private LanguageModelNotOfferedException notOffered() {
    return new LanguageModelNotOfferedException(
        strategies.keySet().stream().map(LanguageModelName::value).toList());
  }
}
