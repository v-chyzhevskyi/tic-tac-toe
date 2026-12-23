package com.tictactoe.session.app;

import com.tictactoe.session.domain.LanguageModelName;

/**
 * Port to the model provider. Each call is exactly one attempt; the thinking budget is the caller's
 * job. Must classify every result as a {@link ModelOutcome} rather than throw.
 */
public interface LanguageModel {

  ModelOutcome ask(LanguageModelName model, ModelPrompt prompt);
}
