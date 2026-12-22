package com.tictactoe.system;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SystemSmokeTest {

  private static final Duration BOOT_TIMEOUT = Duration.ofSeconds(60);

  private static ServiceProcess engine;
  private static ServiceProcess session;

  @BeforeAll
  static void startServices() throws Exception {
    engine = ServiceProcess.start("engine", "engine.jar", Map.of());
    engine.awaitHealthy(BOOT_TIMEOUT);
    session =
        ServiceProcess.start("session", "session.jar", Map.of("ENGINE_BASE_URL", engine.baseUrl()));
    session.awaitHealthy(BOOT_TIMEOUT);
  }

  @AfterAll
  static void stopServices() throws Exception {
    if (session != null) {
      session.close();
    }
    if (engine != null) {
      engine.close();
    }
  }

  @Test
  void bothServicesReportHealthy() throws Exception {
    assertThat(engine.get("/actuator/health").body()).contains("\"status\":\"UP\"");
    assertThat(session.get("/actuator/health").body()).contains("\"status\":\"UP\"");
  }

  @Test
  void sessionServesTheGamePage() throws Exception {
    HttpResponse<String> page = session.get("/index.html");

    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.body()).contains("Start Simulation");
  }
}
