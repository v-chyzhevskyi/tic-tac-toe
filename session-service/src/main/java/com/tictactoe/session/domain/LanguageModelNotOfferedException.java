package com.tictactoe.session.domain;

import java.util.List;

/**
 * A model player has no language model, or one the operator does not offer (AC-03, AC-15). A
 * missing choice is never replaced by the default. Carries the offered list, in order.
 */
public final class LanguageModelNotOfferedException extends RuntimeException {

  private final List<String> availableLanguageModels;

  public LanguageModelNotOfferedException(List<String> availableLanguageModels) {
    super(
        "Choose an offered language model for each model player. Offered: "
            + String.join(", ", availableLanguageModels)
            + ".",
        null,
        false,
        false);
    this.availableLanguageModels = List.copyOf(availableLanguageModels);
  }

  public List<String> availableLanguageModels() {
    return availableLanguageModels;
  }
}
