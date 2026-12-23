package com.tictactoe.session.app;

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

  public Session execute(String strategyX, String strategyO) {
    StrategyName x = catalog.validate(strategyX);
    StrategyName o = catalog.validate(strategyO);
    return sessions.create(
        Session.create(UUID.randomUUID(), x, null, o, null, clock.instant()),
        runningLimit,
        modelLimit);
  }
}
