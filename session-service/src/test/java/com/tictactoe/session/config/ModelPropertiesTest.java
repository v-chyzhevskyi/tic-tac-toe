package com.tictactoe.session.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.session.SentinelKey;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;

@ExtendWith(OutputCaptureExtension.class)
class ModelPropertiesTest {

  private static final SentinelKey KEY = SentinelKey.generate();
  private static final String WITH_KEY = "model.api-key=" + KEY.value();
  private static final String[] OFFER = {
    "model.offered[0]=test/model-a", "model.offered[1]=test/model-b", "model.default=test/model-a"
  };

  @Configuration
  @EnableConfigurationProperties(ModelProperties.class)
  static class Bind {}

  private final ApplicationContextRunner context =
      new ApplicationContextRunner().withUserConfiguration(Bind.class);

  @Test
  void withoutAModelBlockThereIsNoKeyAndTheDefaultLimitsApply() {
    context.run(ctx -> {
      ModelProperties p = ctx.getBean(ModelProperties.class);
      assertThat(p.apiKey().isPresent()).isFalse();
      assertThat(p.baseUrl()).isEqualTo(URI.create("https://api.together.ai"));
      assertThat(p.offered()).isEmpty();
      assertThat(p.attempts()).isEqualTo(3);
      assertThat(p.thinkingTime()).isEqualTo(Duration.ofSeconds(10));
      assertThat(p.attemptLimit()).isEqualTo(Duration.ofSeconds(5));
      assertThat(p.sessionLimit()).isEqualTo(5);
      assertThat(p.connectTimeout()).isEqualTo(Duration.ofSeconds(1));
    });
  }

  @Test
  void aKeyWithAnOfferedListKeepsTheOperatorsOrderAndDefault() {
    context
        .withPropertyValues(
            WITH_KEY,
            "model.offered[0]=test/model-b",
            "model.offered[1]=test/model-a",
            "model.default=test/model-a")
        .run(ctx -> {
          ModelProperties p = ctx.getBean(ModelProperties.class);
          assertThat(p.apiKey().isPresent()).isTrue();
          assertThat(p.offered()).containsExactly("test/model-b", "test/model-a");
          assertThat(p.defaultModel()).isEqualTo("test/model-a");
        });
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void aBlankKeyIsNoKey(String blank) {
    context
        .withPropertyValues("model.api-key=" + blank)
        .run(ctx -> assertThat(ctx.getBean(ModelProperties.class).apiKey().isPresent()).isFalse());
  }

  @Test
  void noKeyIsAValidModeWhateverTheList() {
    context
        .withPropertyValues("model.offered[0]=test/model-a", "model.default=test/model-b")
        .run(ctx -> assertThat(ctx).hasNotFailed());
  }

  @Test
  void aKeyWithAnEmptyListRefusesStartup() {
    assertRefused("model.offered", WITH_KEY);
  }

  @Test
  void aKeyWithADefaultOutsideTheListRefusesStartup() {
    assertRefused(
        "model.default", WITH_KEY, "model.offered[0]=test/model-a", "model.default=test/model-c");
    assertRefused("model.default", WITH_KEY, "model.offered[0]=test/model-a");
  }

  @Test
  void aKeyWithADuplicateOrBlankModelNameRefusesStartup() {
    assertRefused(
        "model.offered",
        WITH_KEY,
        "model.offered[0]=test/model-a",
        "model.offered[1]=test/model-a",
        "model.default=test/model-a");
    assertRefused(
        "model.offered",
        WITH_KEY,
        "model.offered[0]=test/model-a",
        "model.offered[1]= ",
        "model.default=test/model-a");
  }

  @Test
  void limitsOutsideTheirBoundsRefuseStartup() {
    assertRefused("model.attempts", "model.attempts=0");
    assertRefused("model.attempts", "model.attempts=4");
    assertRefused("model.thinking-time", "model.thinking-time=0s");
    assertRefused("model.thinking-time", "model.thinking-time=11s");
    assertRefused("model.attempt-limit", "model.attempt-limit=0s");
    assertRefused("model.session-limit", "model.session-limit=0");
    assertRefused("model.session-limit", "model.session-limit=6");
    assertRefused("model.connect-timeout", "model.connect-timeout=0s");
  }

  @Test
  void theOperatorMayLowerEveryLimit() {
    context
        .withPropertyValues(
            "model.attempts=1",
            "model.thinking-time=1s",
            "model.attempt-limit=1s",
            "model.session-limit=1")
        .run(ctx -> assertThat(ctx).hasNotFailed());
  }

  @Test
  void anAttemptLimitAboveTheThinkingTimeRefusesStartup() {
    assertRefused("model.attempt-limit", "model.thinking-time=3s", "model.attempt-limit=4s");
  }

  @Test
  void toStringNeverShowsTheKey() {
    context
        .withPropertyValues(withKeyAnd(OFFER))
        .run(ctx -> {
          String text = ctx.getBean(ModelProperties.class).toString();
          assertThat(text).contains("ApiKey[redacted]");
          assertThat(KEY.leakIn(text)).isNull();
        });
  }

  @Test
  void aRefusedStartupLogsNoPartOfTheKey(CapturedOutput output) {
    SpringApplication app = new SpringApplication(Bind.class);
    app.setWebApplicationType(WebApplicationType.NONE);
    Throwable failure = null;
    try {
      // Command-line arguments outrank application.yml, so the bad offer really is bound.
      app.run(
              "--model.api-key=" + KEY.value(),
              "--model.offered[0]=test/model-a",
              "--model.default=test/model-c")
          .close();
    } catch (RuntimeException e) {
      failure = e;
    }

    assertThat(failure).isNotNull();
    assertThat(KEY.leakIn(messages(failure))).isNull();
    assertThat(KEY.leakIn(output.getAll())).isNull();
    assertThat(output.getAll()).contains("model.default");
  }

  @Test
  void theShippedConfigurationOffersTwoModelsWithTheFirstAsDefault() {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(Bind.class)
        .withPropertyValues("model.api-key=")
        .run(ctx -> {
          ModelProperties p = ctx.getBean(ModelProperties.class);
          assertThat(p.offered()).containsExactly("Qwen/Qwen3.5-9B", "zai-org/GLM-5.3-Flash");
          assertThat(p.defaultModel()).isEqualTo("Qwen/Qwen3.5-9B");
          assertThat(p.apiKey().isPresent()).isFalse();
          assertThat(ctx.getEnvironment().getProperty("management.endpoints.web.exposure.include"))
              .isEqualTo("health");
        });
  }

  private void assertRefused(String setting, String... properties) {
    context
        .withPropertyValues(properties)
        .run(ctx -> {
          assertThat(ctx).hasFailed();
          String text = messages(ctx.getStartupFailure());
          assertThat(text).contains(setting);
          assertThat(KEY.leakIn(text)).isNull();
        });
  }

  private static String[] withKeyAnd(String... properties) {
    List<String> all = new ArrayList<>(List.of(properties));
    all.add(WITH_KEY);
    return all.toArray(String[]::new);
  }

  private static String messages(Throwable failure) {
    StringBuilder text = new StringBuilder();
    for (Throwable t = failure; t != null; t = t.getCause()) {
      text.append(t).append('\n');
    }
    return text.toString();
  }
}
