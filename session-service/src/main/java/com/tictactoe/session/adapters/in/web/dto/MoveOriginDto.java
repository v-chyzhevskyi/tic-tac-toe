package com.tictactoe.session.adapters.in.web.dto;

import com.tictactoe.session.domain.FallbackReason;
import com.tictactoe.session.domain.MoveOrigin;

/**
 * Where a confirmed move's cell came from, on the wire (openapi.yaml {@code MoveOrigin}). Every key
 * is always present; the ones that do not apply are null. Never carries an answer, a prompt or
 * provider text (AC-16).
 */
public record MoveOriginDto(
    MoveOrigin.Kind kind, Integer attempts, Long thinkingTimeMs, FallbackReason fallbackReason) {

  public static MoveOriginDto of(MoveOrigin origin) {
    return new MoveOriginDto(
        origin.kind(),
        origin.attempts(),
        origin.thinkingTime() == null ? null : origin.thinkingTime().toMillis(),
        origin.fallbackReason());
  }
}
