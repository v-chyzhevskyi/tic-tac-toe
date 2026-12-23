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

  @Override
  public String toString() {
    return "ApiKey[redacted]";
  }
}
