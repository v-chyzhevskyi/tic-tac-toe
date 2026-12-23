package com.tictactoe.system;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One service bootJar running as a child process on a free port. Test isolation (ADR-0007): the
 * child never inherits a {@code MODEL_*} variable, resolves names from the test-only hosts file
 * (the real provider's host is unroutable), and gets no key and a dead loopback provider URL unless
 * the test passes its own {@code model.*} arguments.
 */
final class ServiceProcess implements AutoCloseable {

  private static final HttpClient HTTP =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

  private final String name;
  private final int port;
  private final Process process;
  private final Path log;

  private ServiceProcess(String name, int port, Process process, Path log) {
    this.name = name;
    this.port = port;
    this.process = process;
    this.log = log;
  }

  /**
   * Isolation defaults, each replaced by a test argument with the same name. Loopback only: on
   * macOS a port free on every interface may still belong to another process on 127.0.0.1.
   */
  private static final Map<String, String> ISOLATION =
      Map.of(
          "model.api-key",
          "",
          "model.base-url",
          "http://127.0.0.1:9",
          "server.address",
          "127.0.0.1");

  static ServiceProcess start(String name, String jarProperty, Map<String, String> env)
      throws IOException {
    return start(name, jarProperty, env, Map.of());
  }

  /** As {@link #start(String, String, Map)}, with {@code --name=value} application arguments. */
  static ServiceProcess start(
      String name, String jarProperty, Map<String, String> env, Map<String, String> args)
      throws IOException {
    String jar = System.getProperty(jarProperty);
    if (jar == null) {
      throw new IllegalStateException("System property " + jarProperty + " is not set");
    }
    int port = freePort();
    Path log = Files.createTempFile(name + "-", ".log");
    String java = ProcessHandle.current().info().command().orElse("java");
    List<String> command = new ArrayList<>(List.of(java));
    String hostsFile = System.getProperty("jdk.net.hosts.file");
    if (hostsFile != null) {
      command.add("-Djdk.net.hosts.file=" + hostsFile);
    }
    command.addAll(List.of("-jar", jar));
    Map<String, String> applicationArgs = new TreeMap<>(ISOLATION);
    applicationArgs.putAll(args);
    applicationArgs.forEach((key, value) -> command.add("--" + key + "=" + value));
    ProcessBuilder builder =
        new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile());
    builder.environment().keySet().removeIf(key -> key.startsWith("MODEL_"));
    builder.environment().put("PORT", Integer.toString(port));
    builder.environment().putAll(env);
    return new ServiceProcess(name, port, builder.start(), log);
  }

  int port() {
    return port;
  }

  String baseUrl() {
    return "http://localhost:" + port;
  }

  void awaitHealthy(Duration timeout) throws Exception {
    Instant deadline = Instant.now().plus(timeout);
    while (Instant.now().isBefore(deadline)) {
      if (!process.isAlive()) {
        throw new IllegalStateException(name + " exited early:\n" + Files.readString(log));
      }
      try {
        HttpResponse<String> response = get("/actuator/health");
        if (response.statusCode() == 200 && response.body().contains("\"UP\"")) {
          return;
        }
      } catch (IOException notUpYet) {
        // keep polling
      }
      Thread.sleep(250);
    }
    throw new IllegalStateException(
        name + " not healthy within " + timeout + ":\n" + Files.readString(log));
  }

  HttpResponse<String> get(String path) throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(baseUrl() + path)).timeout(Duration.ofSeconds(2)).build();
    return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
  }

  @Override
  public void close() throws InterruptedException {
    process.destroy();
    if (!process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) {
      process.destroyForcibly().waitFor();
    }
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      return socket.getLocalPort();
    }
  }
}
