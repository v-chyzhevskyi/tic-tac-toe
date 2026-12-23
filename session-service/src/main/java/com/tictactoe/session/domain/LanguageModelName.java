package com.tictactoe.session.domain;

import java.util.Objects;

/**
 * A provider's language model id, verbatim and case-sensitive (for example {@code
 * Qwen/Qwen3.5-9B}). Membership in the operator's offered list is checked by the catalog.
 */
public record LanguageModelName(String value) {

  public LanguageModelName {
    Objects.requireNonNull(value);
    if (value.isBlank()) {
      throw new IllegalArgumentException("a language model name is not blank");
    }
  }

  @Override
  public String toString() {
    return value;
  }
}
