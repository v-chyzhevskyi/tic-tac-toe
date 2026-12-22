package com.tictactoe.session.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class SimulationPropertiesTest {

  @Configuration
  @EnableConfigurationProperties(SimulationProperties.class)
  static class Bind {}

  private final ApplicationContextRunner context =
      new ApplicationContextRunner().withUserConfiguration(Bind.class);

  @Test
  void defaultsApplyWithoutASimulationBlock() {
    context.run(ctx -> {
      SimulationProperties p = ctx.getBean(SimulationProperties.class);
      assertThat(p.pace()).isEqualTo(Duration.ofSeconds(1));
      assertThat(p.retryBudget()).isEqualTo(Duration.ofSeconds(5));
      assertThat(p.initialBackoff()).isEqualTo(Duration.ofMillis(100));
      assertThat(p.maxBackoff()).isEqualTo(Duration.ofSeconds(1));
      assertThat(p.connectTimeout()).isEqualTo(Duration.ofMillis(500));
      assertThat(p.readTimeout()).isEqualTo(Duration.ofSeconds(1));
      assertThat(p.sessionLimit()).isEqualTo(100);
      assertThat(p.heartbeat()).isEqualTo(Duration.ofSeconds(15));
    });
  }

  @Test
  void aPaceInsideTheRangeIsAccepted() {
    context
        .withPropertyValues("simulation.pace=500ms")
        .run(ctx -> assertThat(ctx.getBean(SimulationProperties.class).pace()).hasMillis(500));
  }

  @Test
  void aPaceOutsideTheRangeFailsAtStartup() {
    context.withPropertyValues("simulation.pace=3s").run(ctx -> assertThat(ctx).hasFailed());
    context.withPropertyValues("simulation.pace=100ms").run(ctx -> assertThat(ctx).hasFailed());
  }

  @Test
  void aNonPositiveLimitFailsAtStartup() {
    context
        .withPropertyValues("simulation.session-limit=0")
        .run(ctx -> assertThat(ctx).hasFailed());
  }
}
