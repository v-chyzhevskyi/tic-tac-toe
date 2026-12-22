package com.tictactoe.session.adapters;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** adapters → app → domain: config is the composition root, so no adapter may depend on it. */
class AdaptersLayeringTest {

  @Test
  void noAdapterImportsFromConfig() throws IOException {
    Path adapters = Path.of("src/main/java/com/tictactoe/session/adapters");
    try (Stream<Path> files = Files.walk(adapters)) {
      assertThat(
              files
                  .filter(p -> p.toString().endsWith(".java"))
                  .filter(p -> read(p).contains("import com.tictactoe.session.config."))
                  .map(p -> p.getFileName().toString()))
          .isEmpty();
    }
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
