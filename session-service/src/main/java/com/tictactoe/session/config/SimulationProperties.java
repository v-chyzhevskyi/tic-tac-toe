package com.tictactoe.session.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How simulations run. Bound from {@code simulation.*}; every value is documented here, once. Out
 * of range values fail startup.
 *
 * @param pace wait between two moves of one game; move 1 is played at once. 0.5–2 s, default 1 s
 * @param retryBudget per engine call: how long after the first failed attempt the session keeps
 *     retrying before it errors (ADR-0005). Default 5 s
 * @param initialBackoff first backoff step, doubled after each failure. Default 100 ms
 * @param maxBackoff cap on the backoff step. Default 1 s
 * @param connectTimeout engine connect timeout. Default 500 ms
 * @param readTimeout engine read timeout. Default 1 s
 * @param sessionLimit running-session limit: sessions that are created or running (AC-03). Default
 *     100
 * @param heartbeat SSE keep-alive comment interval while a stream is idle. Default 15 s
 * @param streamTimeout how long one SSE stream stays open before it is closed; the page's
 *     EventSource then reconnects with Last-Event-ID, which is harmless. Default 10 min
 * @param retention when ended and never-started sessions are removed (ADR-0007)
 */
@ConfigurationProperties("simulation")
public record SimulationProperties(
    @DefaultValue("1s") Duration pace,
    @DefaultValue("5s") Duration retryBudget,
    @DefaultValue("100ms") Duration initialBackoff,
    @DefaultValue("1s") Duration maxBackoff,
    @DefaultValue("500ms") Duration connectTimeout,
    @DefaultValue("1s") Duration readTimeout,
    @DefaultValue("100") int sessionLimit,
    @DefaultValue("15s") Duration heartbeat,
    @DefaultValue("10m") Duration streamTimeout,
    @DefaultValue Retention retention) {

  /**
   * Retention (ADR-0007). Invariant across services: the engine's {@code engine.retention.game-ttl}
   * must be at least {@code finished-ttl} + 5 min, so an engine game outlives its session.
   *
   * @param finishedTtl a finished or errored session is removed this long after it ended. Default
   *     20 min
   * @param neverStartedTtl a created session that was never started is removed this long after
   *     creation. Default 15 min
   * @param sweepInterval how often the sweep runs. Default 60 s
   */
  public record Retention(
      @DefaultValue("20m") Duration finishedTtl,
      @DefaultValue("15m") Duration neverStartedTtl,
      @DefaultValue("60s") Duration sweepInterval) {

    public Retention {
      requirePositive("simulation.retention.finished-ttl", finishedTtl);
      requirePositive("simulation.retention.never-started-ttl", neverStartedTtl);
      requirePositive("simulation.retention.sweep-interval", sweepInterval);
    }
  }

  private static final Duration MIN_PACE = Duration.ofMillis(500);
  private static final Duration MAX_PACE = Duration.ofSeconds(2);

  public SimulationProperties {
    if (pace.compareTo(MIN_PACE) < 0 || pace.compareTo(MAX_PACE) > 0) {
      throw new IllegalArgumentException("simulation.pace must be between 0.5 s and 2 s: " + pace);
    }
    requirePositive("simulation.retry-budget", retryBudget);
    requirePositive("simulation.initial-backoff", initialBackoff);
    requirePositive("simulation.max-backoff", maxBackoff);
    requirePositive("simulation.connect-timeout", connectTimeout);
    requirePositive("simulation.read-timeout", readTimeout);
    requirePositive("simulation.stream-timeout", streamTimeout);
    requirePositive("simulation.heartbeat", heartbeat);
    if (sessionLimit < 1) {
      throw new IllegalArgumentException("simulation.session-limit must be at least 1");
    }
  }

  private static void requirePositive(String name, Duration value) {
    if (value.isZero() || value.isNegative()) {
      throw new IllegalArgumentException(name + " must be positive: " + value);
    }
  }
}
