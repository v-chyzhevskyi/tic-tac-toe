package com.tictactoe.engine.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Engine settings, bound from {@code engine.*}.
 *
 * @param retention when idle games are removed (ADR-0007)
 */
@ConfigurationProperties("engine")
public record EngineProperties(@DefaultValue Retention retention) {

  /**
   * Retention. Invariant across services: {@code game-ttl} must be at least the session service's
   * {@code simulation.retention.finished-ttl} + 5 min, so a game outlives its session.
   *
   * @param gameTtl a game is removed this long after its last activity (creation or last applied
   *     move). Default 25 min
   * @param sweepInterval how often the sweep runs. Default 60 s
   */
  public record Retention(
      @DefaultValue("25m") Duration gameTtl, @DefaultValue("60s") Duration sweepInterval) {}
}
