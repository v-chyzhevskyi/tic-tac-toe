package com.tictactoe.session.config;

import com.tictactoe.session.app.ExpireSessions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the session retention sweep. */
@Component
class RetentionSchedule {

  private static final Logger log = LoggerFactory.getLogger(RetentionSchedule.class);

  private final ExpireSessions expireSessions;

  RetentionSchedule(ExpireSessions expireSessions) {
    this.expireSessions = expireSessions;
  }

  @Scheduled(
      fixedDelayString = "${simulation.retention.sweep-interval:60s}",
      initialDelayString = "${simulation.retention.sweep-interval:60s}")
  void sweep() {
    int removed = expireSessions.execute();
    if (removed > 0) {
      log.info("Retention removed {} sessions", removed);
    }
  }
}
