package com.tictactoe.engine.config;

import com.tictactoe.engine.app.ExpireGames;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the game retention sweep. */
@Component
class RetentionSchedule {

  private static final Logger log = LoggerFactory.getLogger(RetentionSchedule.class);

  private final ExpireGames expireGames;

  RetentionSchedule(ExpireGames expireGames) {
    this.expireGames = expireGames;
  }

  @Scheduled(
      fixedDelayString = "${engine.retention.sweep-interval:60s}",
      initialDelayString = "${engine.retention.sweep-interval:60s}")
  void sweep() {
    int removed = expireGames.execute();
    if (removed > 0) {
      log.info("Retention removed {} games", removed);
    }
  }
}
