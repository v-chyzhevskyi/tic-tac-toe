package com.tictactoe.session.config;

import com.tictactoe.session.adapters.in.web.StreamSettings;
import com.tictactoe.session.adapters.out.engine.EngineClient;
import com.tictactoe.session.adapters.out.memory.InMemorySessionRepository;
import com.tictactoe.session.app.CreateSession;
import com.tictactoe.session.app.EnginePort;
import com.tictactoe.session.app.ExpireSessions;
import com.tictactoe.session.app.GetSession;
import com.tictactoe.session.app.Pacer;
import com.tictactoe.session.app.SessionFeed;
import com.tictactoe.session.app.SessionRepository;
import com.tictactoe.session.app.SimulationRunner;
import com.tictactoe.session.app.StartSimulation;
import com.tictactoe.session.domain.RetryBudget;
import com.tictactoe.session.domain.strategy.ModelAvailability;
import com.tictactoe.session.domain.strategy.RandomStrategy;
import com.tictactoe.session.domain.strategy.RuleBasedStrategy;
import com.tictactoe.session.domain.strategy.Strategy;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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

  /** Random and rule-based; the model strategy is unavailable until a key is wired (T12). */
  @Bean
  StrategyCatalog strategyCatalog(Random random) {
    Map<String, Strategy> base = new LinkedHashMap<>();
    base.put("random", new RandomStrategy(random));
    base.put("rule-based", new RuleBasedStrategy());
    return new StrategyCatalog(base, ModelAvailability.noKey());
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
