package com.tictactoe.session.config;

import com.tictactoe.session.adapters.out.model.ApiKey;
import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;

/**
 * The model strategy (sad §8 Configuration). Bound from {@code model.*}; every value is documented
 * here, once. An inconsistent set refuses start-up with an error that names the setting, never its
 * value. No key is not an error: the model strategy is then unavailable (AC-13). The caps are hard:
 * the operator may lower a limit, never raise it (spec §6).
 *
 * @param apiKey the operator's provider key, from {@code MODEL_PROVIDER_KEY} only; redacted
 *     everywhere (ADR-0007). Empty means no key
 * @param baseUrl the provider's API root. Default {@code https://api.together.ai}
 * @param offered the language models a demo viewer may choose, in display order. Checked only when
 *     a key is set: then not empty, no blank or duplicate name
 * @param defaultModel {@code model.default}: the pre-selected model; one of {@code offered} when a
 *     key is set
 * @param attempts per model move, 1–3. Default 3
 * @param thinkingTime per model move, from the moment it is asked, 1–10 s. Default 10 s
 * @param attemptLimit per attempt, 1–10 s and at most the thinking time (ADR-0003). Default 5 s
 * @param sessionLimit sessions with a model player created or running at once, 1–5. Default 5
 * @param connectTimeout provider connect timeout. Default 1 s
 */
@ConfigurationProperties("model")
public record ModelProperties(
    ApiKey apiKey,
    @DefaultValue("https://api.together.ai") URI baseUrl,
    @DefaultValue List<String> offered,
    @Name("default") String defaultModel,
    @DefaultValue("3") int attempts,
    @DefaultValue("10s") Duration thinkingTime,
    @DefaultValue("5s") Duration attemptLimit,
    @DefaultValue("5") int sessionLimit,
    @DefaultValue("1s") Duration connectTimeout) {

  private static final int MAX_ATTEMPTS = 3;
  private static final int MAX_SESSIONS = 5;
  private static final Duration ONE_SECOND = Duration.ofSeconds(1);
  private static final Duration MAX_THINKING_TIME = Duration.ofSeconds(10);

  public ModelProperties {
    apiKey = apiKey == null ? ApiKey.absent() : apiKey;
    offered = offered == null ? List.of() : List.copyOf(offered);
    if (attempts < 1 || attempts > MAX_ATTEMPTS) {
      throw new IllegalArgumentException("model.attempts must be between 1 and " + MAX_ATTEMPTS);
    }
    requireBetween("model.thinking-time", thinkingTime, ONE_SECOND, MAX_THINKING_TIME);
    requireBetween("model.attempt-limit", attemptLimit, ONE_SECOND, MAX_THINKING_TIME);
    if (attemptLimit.compareTo(thinkingTime) > 0) {
      throw new IllegalArgumentException(
          "model.attempt-limit must not be longer than model.thinking-time");
    }
    if (sessionLimit < 1 || sessionLimit > MAX_SESSIONS) {
      throw new IllegalArgumentException(
          "model.session-limit must be between 1 and " + MAX_SESSIONS);
    }
    if (connectTimeout.isZero() || connectTimeout.isNegative()) {
      throw new IllegalArgumentException("model.connect-timeout must be positive");
    }
    if (apiKey.isPresent()) {
      requireConsistentOffer(offered, defaultModel);
    }
  }

  private static void requireConsistentOffer(List<String> offered, String defaultModel) {
    if (offered.isEmpty()) {
      throw new IllegalArgumentException(
          "model.offered must name at least one language model when a key is set");
    }
    Set<String> seen = new HashSet<>();
    for (String name : offered) {
      if (name == null || name.isBlank()) {
        throw new IllegalArgumentException("model.offered must not contain a blank name");
      }
      if (!seen.add(name)) {
        throw new IllegalArgumentException("model.offered must not name a model twice");
      }
    }
    if (defaultModel == null || !seen.contains(defaultModel)) {
      throw new IllegalArgumentException("model.default must be one of model.offered");
    }
  }

  private static void requireBetween(String name, Duration value, Duration min, Duration max) {
    if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
      throw new IllegalArgumentException(name + " must be between " + min + " and " + max);
    }
  }
}
