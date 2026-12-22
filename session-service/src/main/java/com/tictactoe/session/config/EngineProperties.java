package com.tictactoe.session.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the Game Engine Service lives. Bound from {@code engine.*} (env {@code ENGINE_BASE_URL}).
 */
@ConfigurationProperties(prefix = "engine")
public record EngineProperties(URI baseUrl) {}
