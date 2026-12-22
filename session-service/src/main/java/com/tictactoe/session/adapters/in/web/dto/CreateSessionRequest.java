package com.tictactoe.session.adapters.in.web.dto;

/** {@code POST /api/v1/sessions}. Free strings: an unknown value is a business error (422). */
public record CreateSessionRequest(String strategyX, String strategyO) {}
