package com.tictactoe.engine.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class DomainPurityTest {

  @Test
  void domainHasNoSpringImports() throws IOException {
    Path domain = Path.of("src/main/java/com/tictactoe/engine/domain");
    try (Stream<Path> files = Files.walk(domain)) {
      assertThat(
              files
                  .filter(p -> p.toString().endsWith(".java"))
                  .filter(p -> {
                    try {
                      return Files.readString(p).contains("import org.springframework");
                    } catch (IOException e) {
                      throw new IllegalStateException(e);
                    }
                  }))
          .isEmpty();
    }
  }
}
