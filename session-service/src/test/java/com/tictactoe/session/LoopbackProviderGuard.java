package com.tictactoe.session;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * Test-only guard (ADR-0007): fails any application started in a test whose {@code model.base-url}
 * is not a loopback address, before a single bean exists. Registered for every test through {@code
 * META-INF/spring.factories} on the test classpath.
 */
public final class LoopbackProviderGuard
    implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

  static final String DEFAULT_BASE_URL = "https://api.together.ai";

  @Override
  public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
    String baseUrl = event.getEnvironment().getProperty("model.base-url", DEFAULT_BASE_URL);
    if (!isLoopback(baseUrl)) {
      throw new IllegalStateException(
          "model.base-url must be a loopback address in tests, so no test reaches the real"
              + " model provider: "
              + baseUrl);
    }
  }

  static boolean isLoopback(String baseUrl) {
    String host;
    try {
      host = URI.create(baseUrl).getHost();
    } catch (IllegalArgumentException e) {
      return false;
    }
    if (host == null) {
      return false;
    }
    if (host.equals("localhost")) {
      return true;
    }
    boolean literal =
        host.startsWith("[") || host.chars().allMatch(c -> c == '.' || Character.isDigit(c));
    if (!literal) {
      return false; // never resolve a name here
    }
    try {
      return InetAddress.getByName(host).isLoopbackAddress();
    } catch (UnknownHostException e) {
      return false;
    }
  }
}
