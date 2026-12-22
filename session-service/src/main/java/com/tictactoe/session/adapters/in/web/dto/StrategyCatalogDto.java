package com.tictactoe.session.adapters.in.web.dto;

import java.util.List;

/** {@code GET /api/v1/strategies}. */
public record StrategyCatalogDto(List<String> strategies) {}
