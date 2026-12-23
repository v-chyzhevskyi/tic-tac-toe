package com.tictactoe.session.adapters.out.model;

/**
 * The operator's model provider key (ADR-0007). It cannot be printed: {@code toString} is {@code
 * ApiKey[redacted]}, and the value is reachable only from this package, where the provider client
 * puts it into the {@code Authorization} header. A blank key is no key.
 */
public final class ApiKey {

  private static final ApiKey ABSENT = new ApiKey(null);

  private final String value;

  private ApiKey(String value) {
    this.value = value;
  }

  /** The key from configuration; null or blank is no key. Used by configuration binding. */
  public static ApiKey of(String value) {
    return value == null || value.isBlank() ? ABSENT : new ApiKey(value.strip());
  }

  public static ApiKey absent() {
    return ABSENT;
  }

  public boolean isPresent() {
    return value != null;
  }

  /** Only for the {@code Authorization} header. */
  String value() {
    if (value == null) {
      throw new IllegalStateException("no model provider key is configured");
    }
    return value;
  }

  /**
   * The text with every run of four or more consecutive characters of the key replaced, so a
   * provider body that echoes the key, whole or in part, can be logged at DEBUG (ADR-0007).
   */
  String redactIn(String text) {
    if (value == null || text == null) {
      return text;
    }
    StringBuilder out = new StringBuilder(text.length());
    int i = 0;
    while (i < text.length()) {
      int run = 0;
      while (i + run < text.length() && value.contains(text.substring(i, i + run + 1))) {
        run++;
      }
      if (run >= 4) {
        out.append("[redacted]");
        i += run;
      } else {
        out.append(text.charAt(i));
        i++;
      }
    }
    return out.toString();
  }

  @Override
  public String toString() {
    return "ApiKey[redacted]";
  }
}
