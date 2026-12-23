package com.tictactoe.session.slice;

import com.tictactoe.session.app.Pacer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A {@link Pacer} that does not wait, for slices that assert only what a game ends with (its moves,
 * origins, terminal event and provider journal), never how long it took: {@code
 * ProviderFailureSliceTest} and {@code KeyConfidentialitySliceTest}. A game in the importing slices
 * skips up to eight 500 ms paces (there is none before the first move), keeping the whole suite
 * within spec §6 "full suite ≤ 3 min". The real pace stays in the slices that measure it ({@code
 * ModelPaceSliceTest}, {@code ModelMoveSliceTest}, {@code ModelShutdownSliceTest}).
 *
 * <p>The same port also waits out the engine retry backoff ({@code SimulationRunner.withRetry}), so
 * this pacer removes the backoff too. Never import it in a slice whose engine fails: the retries
 * would run in a tight loop for the whole retry budget ({@code EngineFailureSliceTest} keeps the
 * real pacer for that reason).
 */
@TestConfiguration(proxyBeanMethods = false)
class NoPaceConfig {

  @Bean
  @Primary
  Pacer noPace() {
    return duration -> {
      if (Thread.interrupted()) {
        throw new InterruptedException();
      }
    };
  }
}
