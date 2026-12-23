package com.tictactoe.session.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.session.adapters.out.model.TogetherLanguageModel;
import com.tictactoe.session.app.CreateSession;
import com.tictactoe.session.app.GetSession;
import com.tictactoe.session.app.LanguageModel;
import com.tictactoe.session.app.ModelStrategy;
import com.tictactoe.session.app.SessionFeed;
import com.tictactoe.session.app.SimulationRunner;
import com.tictactoe.session.app.StartSimulation;
import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootTest
class SessionConfigTest {

  @Autowired CreateSession createSession;
  @Autowired StartSimulation startSimulation;
  @Autowired GetSession getSession;
  @Autowired SimulationRunner runner;
  @Autowired SessionFeed feed;
  @Autowired StrategyCatalog catalog;
  @Autowired ExecutorService simulationExecutor;
  @Autowired ApplicationContext context;

  @Test
  void wiresTheUseCasesAndTheCatalog() {
    assertThat(catalog.names()).containsExactly("random", "rule-based");
    assertThat(createSession).isNotNull();
    assertThat(startSimulation).isNotNull();
    assertThat(getSession).isNotNull();
    assertThat(runner).isNotNull();
    assertThat(feed).isNotNull();
  }

  @Test
  void withoutAKeyNoProviderClientIsBuiltAndTheModelStrategyIsUnavailable() {
    assertThat(catalog.modelAvailability().isAvailable()).isFalse();
    assertThat(context.getBeansOfType(LanguageModel.class)).isEmpty();
    assertThat(context.containsBean("modelExecutor")).isFalse();
  }

  /** A key and a loopback base URL: nothing is called at start-up (none listens on port 9). */
  @Nested
  @SpringBootTest(
      properties = {
        "model.api-key=not-a-real-key-for-wiring-tests",
        "model.offered=test/model-a,test/model-b",
        "model.default=test/model-b"
      })
  class WithAKey {

    @Autowired StrategyCatalog keyed;
    @Autowired ApplicationContext keyedContext;

    @Test
    void oneModelStrategyIsBoundToEachOfferedLanguageModel() {
      assertThat(keyed.names()).containsExactly("random", "rule-based", "model");
      assertThat(keyed.modelAvailability().offered())
          .containsExactly(
              new LanguageModelName("test/model-a"), new LanguageModelName("test/model-b"));
      assertThat(keyed.modelAvailability().defaultModel())
          .isEqualTo(new LanguageModelName("test/model-b"));
      for (String name : List.of("test/model-a", "test/model-b")) {
        assertThat(keyed.resolve(StrategyName.MODEL, new LanguageModelName(name)))
            .isInstanceOfSatisfying(
                ModelStrategy.class,
                strategy ->
                    assertThat(strategy.languageModel()).isEqualTo(new LanguageModelName(name)));
      }
    }

    @Test
    void theProviderClientAndItsVirtualHelperThreadsAreBuilt() throws Exception {
      assertThat(keyedContext.getBean(LanguageModel.class))
          .isInstanceOf(TogetherLanguageModel.class);
      ExecutorService helpers = keyedContext.getBean("modelExecutor", ExecutorService.class);
      CompletableFuture<Boolean> virtual = new CompletableFuture<>();
      helpers.execute(() -> virtual.complete(Thread.currentThread().isVirtual()));
      assertThat(virtual.get(5, TimeUnit.SECONDS)).isTrue();
    }
  }

  /** The test context cache pauses (stops) and restarts contexts; only a close stops play. */
  @Test
  void aPausedAndRestartedContextStillRunsSimulations() throws Exception {
    ConfigurableApplicationContext configurable = (ConfigurableApplicationContext) context;
    configurable.stop();
    configurable.start();

    CompletableFuture<Boolean> ran = new CompletableFuture<>();
    simulationExecutor.execute(() -> ran.complete(true));
    assertThat(ran.get(5, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void simulationsRunOnVirtualThreads() throws Exception {
    CompletableFuture<Boolean> virtual = new CompletableFuture<>();
    simulationExecutor.execute(() -> virtual.complete(Thread.currentThread().isVirtual()));

    assertThat(virtual.get(5, TimeUnit.SECONDS)).isTrue();
  }
}
