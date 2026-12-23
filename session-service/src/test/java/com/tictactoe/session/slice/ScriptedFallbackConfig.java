package com.tictactoe.session.slice;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A {@link Random} whose fallback picks play a known draw: over the empty cells (row-major) the
 * indices 0, 3, 6, 0, 4, 3, 0, 1, 0 place X 0, O 4, X 8, O 1, X 7, O 6, X 2, O 5, X 3. So an
 * always-unusable model game lasts all nine moves.
 */
@TestConfiguration(proxyBeanMethods = false)
class ScriptedFallbackConfig {

  static final int[] DRAW = {0, 3, 6, 0, 4, 3, 0, 1, 0};

  @Bean
  @Primary
  Random scriptedRandom() {
    AtomicInteger next = new AtomicInteger();
    return new Random() {
      @Override
      public int nextInt(int bound) {
        int index = DRAW[next.getAndIncrement() % DRAW.length];
        if (index >= bound) {
          throw new IllegalStateException("scripted index " + index + " out of " + bound);
        }
        return index;
      }
    };
  }
}
