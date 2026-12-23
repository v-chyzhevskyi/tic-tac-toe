package com.tictactoe.session.slice;

import com.tictactoe.session.app.Pacer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A {@link Pacer} that does not wait, for slices that assert only what a game ends with (its moves,
 * origins, terminal event and provider journal), never how long it took. The real pace stays in the
 * slices that measure it ({@code ModelPaceSliceTest}, {@code ModelMoveSliceTest}), so a model game
 * in these slices takes milliseconds instead of nine 500 ms paces, keeping the whole suite within
 * spec §6 "full suite ≤ 3 min".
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
