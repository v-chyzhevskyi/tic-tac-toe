package com.tictactoe.session.adapters.in.web.dto;

/**
 * {@code POST /api/v1/sessions}. Free strings: an unknown value is a business error (422). An
 * omitted strategy is null and gets that player's default ({@code CreateSession}). A language model
 * is named only for a model player; an omitted one is null and is never replaced by the default.
 * Any other property, a key above all, is refused as malformed (400).
 */
public record CreateSessionRequest(
    String strategyX, String strategyO, String languageModelX, String languageModelO) {

  /** What a create without a body asks for: every default. */
  public static final CreateSessionRequest EMPTY = new CreateSessionRequest(null, null, null, null);
}
