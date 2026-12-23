package com.tictactoe.session.config;

import com.tictactoe.session.adapters.in.web.StreamSettings;
import com.tictactoe.session.adapters.out.engine.EngineClient;
import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.adapters.out.model.TogetherLanguageModel;
import com.tictactoe.session.app.CreateSession;
import com.tictactoe.session.app.EnginePort;
import com.tictactoe.session.app.ExpireSessions;
import com.tictactoe.session.app.GetSession;
import com.tictactoe.session.app.LanguageModel;
import com.tictactoe.session.app.ModelStrategy;
import com.tictactoe.session.app.Pacer;
import com.tictactoe.session.app.SessionFeed;
import com.tictactoe.session.app.SessionRepository;
import com.tictactoe.session.app.SimulationRunner;
import com.tictactoe.session.app.StartSimulation;
import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.RetryBudget;
import com.tictactoe.session.domain.ThinkingBudget;
import com.tictactoe.session.domain.strategy.ModelAvailability;
import com.tictactoe.session.domain.strategy.RandomStrategy;
import com.tictactoe.session.domain.strategy.RuleBasedStrategy;
import com.tictactoe.session.domain.strategy.Strategy;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

/** Wires the session service. Plain classes, constructor injection only. */
@Configuration
@EnableScheduling
public class SessionConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  Random random() {
    return new Random();
  }

  @Bean
  Pacer pacer() {
    return Thread::sleep;
  }

  /** One virtual thread per simulation (ADR-0004). Interrupted on shutdown, so it never hangs. */
  @Bean(destroyMethod = "shutdownNow")
  @Primary
  ExecutorService simulationExecutor() {
    return Executors.newVirtualThreadPerTaskExecutor();
  }

  @Bean
  EnginePort engineClient(
      ObjectProvider<RestClient.Builder> builder,
      EngineProperties engine,
      SimulationProperties simulation) {
    return new EngineClient(
        builder.getIfAvailable(RestClient::builder),
        engine.baseUrl(),
        simulation.connectTimeout(),
        simulation.readTimeout());
  }

  /**
   * The provider client, built only when a key is configured. Start-up and health never call it.
   * Its read timeout is the attempt limit, a backstop for a call that outlives its waiter.
   */
  @Bean
  @Conditional(ProviderKeyConfigured.class)
  LanguageModel languageModel(ObjectProvider<RestClient.Builder> builder, ModelProperties model) {
    return new TogetherLanguageModel(
        builder.getIfAvailable(RestClient::builder),
        model.baseUrl(),
        model.apiKey(),
        model.connectTimeout(),
        model.attemptLimit());
  }

  /** One virtual helper thread per provider call, so a call can be cut at its deadline. */
  @Bean(destroyMethod = "shutdownNow")
  @Conditional(ProviderKeyConfigured.class)
  ExecutorService modelExecutor() {
    return Executors.newVirtualThreadPerTaskExecutor();
  }

  /**
   * Random and rule-based and, only with a key, one model strategy per offered language model, each
   * asking only its own model within a thinking budget from {@link ModelProperties}.
   */
  @Bean
  StrategyCatalog strategyCatalog(
      Random random,
      Clock clock,
      ModelProperties model,
      ObjectProvider<LanguageModel> languageModel,
      @Qualifier("modelExecutor") ObjectProvider<ExecutorService> modelExecutor) {
    Map<String, Strategy> base = new LinkedHashMap<>();
    base.put("random", new RandomStrategy(random));
    base.put("rule-based", new RuleBasedStrategy());
    LanguageModel provider = languageModel.getIfAvailable();
    if (!model.apiKey().isPresent() || provider == null) {
      return new StrategyCatalog(base, ModelAvailability.noKey());
    }
    ExecutorService helpers = modelExecutor.getObject();
    Map<LanguageModelName, Strategy> strategies = new LinkedHashMap<>();
    for (String name : model.offered()) {
      LanguageModelName languageModelName = new LanguageModelName(name);
      strategies.put(
          languageModelName,
          new ModelStrategy(
              languageModelName,
              provider,
              clock,
              helpers,
              random,
              askedAt ->
                  new ThinkingBudget(
                      clock,
                      askedAt,
                      model.attempts(),
                      model.thinkingTime(),
                      model.attemptLimit())));
    }
    return new StrategyCatalog(
        base, ModelAvailability.offering(strategies, new LanguageModelName(model.defaultModel())));
  }

  /** Interrupts the simulations and the model calls, then closes the streams, at shutdown. */
  @Bean
  StopSimulationsFirst stopSimulationsFirst(
      ExecutorService simulationExecutor,
      @Qualifier("modelExecutor") ObjectProvider<ExecutorService> modelExecutor,
      SessionFeed feed) {
    Map<String, ExecutorService> executors = new LinkedHashMap<>();
    executors.put("simulation", simulationExecutor);
    modelExecutor.ifAvailable(executor -> executors.put("model call", executor));
    return new StopSimulationsFirst(executors, feed, Duration.ofSeconds(1));
  }

  @Bean
  InMemorySessionRepository sessionRepository() {
    return new InMemorySessionRepository();
  }

  @Bean
  SessionFeed sessionFeed() {
    return new SessionFeed();
  }

  @Bean
  SimulationRunner simulationRunner(
      SessionRepository sessions,
      SessionFeed feed,
      EnginePort engine,
      StrategyCatalog catalog,
      Pacer pacer,
      Clock clock,
      ExecutorService simulationExecutor,
      Random random,
      SimulationProperties simulation) {
    return new SimulationRunner(
        sessions,
        feed,
        engine,
        catalog,
        pacer,
        clock,
        simulationExecutor,
        simulation.pace(),
        () ->
            new RetryBudget(
                clock,
                random,
                simulation.retryBudget(),
                simulation.initialBackoff(),
                simulation.maxBackoff(),
                simulation.connectTimeout().plus(simulation.readTimeout())));
  }

  @Bean
  StreamSettings streamSettings(SimulationProperties simulation) {
    return new StreamSettings(simulation.heartbeat(), simulation.streamTimeout());
  }

  @Bean
  CreateSession createSession(
      StrategyCatalog catalog,
      SessionRepository sessions,
      Clock clock,
      SimulationProperties simulation,
      ModelProperties model) {
    return new CreateSession(
        catalog, sessions, clock, simulation.sessionLimit(), model.sessionLimit());
  }

  @Bean
  StartSimulation startSimulation(
      SessionRepository sessions, SimulationRunner runner, Clock clock) {
    return new StartSimulation(sessions, runner, clock);
  }

  @Bean
  GetSession getSession(SessionRepository sessions) {
    return new GetSession(sessions);
  }

  @Bean
  ExpireSessions expireSessions(
      SessionRepository sessions, SessionFeed feed, Clock clock, SimulationProperties simulation) {
    return new ExpireSessions(
        sessions,
        feed,
        clock,
        simulation.retention().finishedTtl(),
        simulation.retention().neverStartedTtl());
  }
}
