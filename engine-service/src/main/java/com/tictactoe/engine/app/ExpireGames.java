package com.tictactoe.engine.app;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Removes games idle for the retention TTL (ADR-0007). An identical retry is not activity. */
public class ExpireGames {

  private final GameRepository games;
  private final Clock clock;
  private final Duration ttl;

  public ExpireGames(GameRepository games, Clock clock, Duration ttl) {
    this.games = games;
    this.clock = clock;
    this.ttl = ttl;
  }

  /** Returns how many games were removed. */
  public int execute() {
    Instant now = clock.instant();
    return games.removeIf(game -> !now.isBefore(game.lastActivityAt().plus(ttl)));
  }
}
