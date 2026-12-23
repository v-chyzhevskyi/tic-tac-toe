package com.tictactoe.session.domain;

/**
 * The model strategy was asked for but no model provider key is configured (AC-13). The page and a
 * crafted request get the same reason; no session was created.
 */
public final class ModelUnavailableException extends RuntimeException {

  public static final String NO_KEY = "No model provider key is configured.";

  public ModelUnavailableException() {
    super(NO_KEY, null, false, false);
  }
}
