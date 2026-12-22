package com.tictactoe.session.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tictactoe.session.app.CreateSession;
import com.tictactoe.session.app.GetSession;
import com.tictactoe.session.app.SessionFeed;
import com.tictactoe.session.app.SimulationRunner;
import com.tictactoe.session.app.StartSimulation;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class SessionConfigTest {

  @Autowired CreateSession createSession;
  @Autowired StartSimulation startSimulation;
  @Autowired GetSession getSession;
  @Autowired SimulationRunner runner;
  @Autowired SessionFeed feed;
  @Autowired StrategyCatalog catalog;
  @Autowired ExecutorService simulationExecutor;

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
  void simulationsRunOnVirtualThreads() throws Exception {
    CompletableFuture<Boolean> virtual = new CompletableFuture<>();
    simulationExecutor.execute(() -> virtual.complete(Thread.currentThread().isVirtual()));

    assertThat(virtual.get(5, TimeUnit.SECONDS)).isTrue();
  }
}
