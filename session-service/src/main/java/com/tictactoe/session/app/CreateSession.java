package com.tictactoe.session.app;

import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.ModelUnavailableException;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.time.Clock;
import java.util.UUID;

/**
 * Creates a session in state CREATED. Strategies are checked first, then a slot under the
 * running-session limit (and, with a model player, under the model-session limit) is reserved
 * atomically, so a refused create leaves nothing behind.
 */
public class CreateSession {

  private final StrategyCatalog catalog;
  private final SessionRepository sessions;
  private final Clock clock;
  private final int runningLimit;
  private final int modelLimit;

  public CreateSession(
      StrategyCatalog catalog,
      SessionRepository sessions,
      Clock clock,
      int runningLimit,
      int modelLimit) {
    this.catalog = catalog;
    this.sessions = sessions;
    this.clock = clock;
    this.runningLimit = runningLimit;
    this.modelLimit = modelLimit;
  }

  /**
   * Checked in the contract's order (openapi createSession): the model strategy without a key, an
   * unknown strategy, a missing or unoffered language model (X, then O; never defaulted), a
   * language model for a non-model strategy (X, then O), then the running-session and the
   * model-session limits.
   */
  public Session execute(
      String strategyX, String languageModelX, String strategyO, String languageModelO) {
    if (catalog.isUnavailableModel(strategyX) || catalog.isUnavailableModel(strategyO)) {
      throw new ModelUnavailableException();
    }
    StrategyName x = catalog.validate(strategyX);
    StrategyName o = catalog.validate(strategyO);
    LanguageModelName modelX = catalog.validateLanguageModel(x, languageModelX);
    LanguageModelName modelO = catalog.validateLanguageModel(o, languageModelO);
    catalog.requireNoLanguageModel(x, languageModelX);
    catalog.requireNoLanguageModel(o, languageModelO);
    return sessions.create(
        Session.create(UUID.randomUUID(), x, modelX, o, modelO, clock.instant()),
        runningLimit,
        modelLimit);
  }
}
