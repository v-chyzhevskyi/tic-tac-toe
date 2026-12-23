package com.tictactoe.session;

import java.security.SecureRandom;

/**
 * A generated stand-in for the operator's key, drawn from letters that do not form words, ids or
 * log text, so finding any 4 consecutive characters of it in an output means the key leaked (spec
 * §6 Key confidentiality).
 */
public final class SentinelKey {

  private static final String ALPHABET = "QXZJVKWqxzjvkw";
  private static final int RUN = 4;

  private final String value;

  private SentinelKey(String value) {
    this.value = value;
  }

  public static SentinelKey generate() {
    SecureRandom random = new SecureRandom();
    StringBuilder key = new StringBuilder("zq");
    for (int i = 0; i < 38; i++) {
      key.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
    }
    return new SentinelKey(key.toString());
  }

  public String value() {
    return value;
  }

  /** The first 4-character run of the key found in {@code text}, or null when there is none. */
  public String leakIn(String text) {
    if (text == null) {
      return null;
    }
    for (int i = 0; i + RUN <= value.length(); i++) {
      String run = value.substring(i, i + RUN);
      if (text.contains(run)) {
        return run;
      }
    }
    return null;
  }
}
