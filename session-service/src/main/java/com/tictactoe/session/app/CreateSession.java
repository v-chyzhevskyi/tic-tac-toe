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

  /** The players of a create that names no strategy; the page preselects the same two. */
  static final String DEFAULT_STRATEGY_X = "rule-based";

  static final String DEFAULT_STRATEGY_O = "random";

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
   * A null strategy is that player's default. Checked in the contract's order (openapi
   * createSession): the model strategy without a key, an unknown strategy, a missing or unoffered
   * language model (X, then O; never defaulted), a language model for a non-model strategy (X, then
   * O), then the running-session and the model-session limits.
   */
  public Session execute(
      String strategyX, String languageModelX, String strategyO, String languageModelO) {
    String nameX = strategyX == null ? DEFAULT_STRATEGY_X : strategyX;
    String nameO = strategyO == null ? DEFAULT_STRATEGY_O : strategyO;
    if (catalog.isUnavailableModel(nameX) || catalog.isUnavailableModel(nameO)) {
      throw new ModelUnavailableException();
    }
    StrategyName x = catalog.validate(nameX);
    StrategyName o = catalog.validate(nameO);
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
