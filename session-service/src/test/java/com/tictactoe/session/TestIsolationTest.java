package com.tictactoe.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/** No test can reach the real model provider or pick up the operator's key (AC-18, ADR-0007). */
class TestIsolationTest {

  @Configuration
  static class Empty {}

  @Test
  void theRealProviderHostResolvesToAnUnroutableAddress() throws Exception {
    assertThat(InetAddress.getByName("api.together.ai").getHostAddress()).isEqualTo("192.0.2.1");
    assertThat(InetAddress.getByName("localhost").isLoopbackAddress()).isTrue();
  }

  @Test
  void theOperatorsKeyVariableIsStrippedFromTheTestJvm() {
    assertThat(System.getenv("MODEL_PROVIDER_KEY")).isNull();
    assertThat(System.getenv()).noneSatisfy((name, value) -> assertThat(name).startsWith("MODEL_"));
  }

  @Test
  void everyTestContextHasNoKeyAndALoopbackProviderByDefault() {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(Empty.class)
        .run(ctx -> {
          assertThat(ctx.getEnvironment().getProperty("model.api-key")).isEmpty();
          assertThat(ctx.getEnvironment().getProperty("model.base-url"))
              .isEqualTo("http://127.0.0.1:9");
        });
  }

  @Test
  void aContextWithANonLoopbackProviderUrlFailsFast() {
    Throwable failure = startWith("--model.base-url=https://api.together.ai");

    assertThat(failure).isNotNull();
    assertThat(failure).hasStackTraceContaining("model.base-url must be a loopback address");
  }

  @Test
  void aContextWithALoopbackProviderUrlStarts() {
    assertThat(startWith("--model.base-url=http://localhost:1234")).isNull();
    assertThat(startWith("--model.base-url=http://127.0.0.1:9")).isNull();
    assertThat(startWith("--model.base-url=http://[::1]:9")).isNull();
  }

  private static Throwable startWith(String arg) {
    SpringApplication app = new SpringApplication(Empty.class);
    app.setWebApplicationType(WebApplicationType.NONE);
    try (ConfigurableApplicationContext ignored = app.run(arg)) {
      return null;
    } catch (RuntimeException e) {
      return e;
    }
  }
}
