package com.tictactoe.session.adapters.in.web.dto;

import com.tictactoe.session.domain.ConfirmedMove;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SimulationState;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A session's details (US-07, AC-15). The game status is the engine's, shown apart from state. Each
 * move carries its origin; each player its language model, or null (AC-01, AC-12).
 */
public record SessionDetailsDto(
    UUID id,
    String strategyX,
    String languageModelX,
    String strategyO,
    String languageModelO,
    SimulationState state,
    UUID gameId,
    List<Mark> board,
    GameStatus gameStatus,
    Player winner,
    List<CellDto> winningLine,
    List<ConfirmedMoveDto> moves,
    SessionErrorDto error,
    Instant startedAt,
    Instant endedAt) {

  public record ConfirmedMoveDto(
      int seq, Player player, CellDto cell, Instant confirmedAt, MoveOriginDto origin) {
    public static ConfirmedMoveDto of(ConfirmedMove move) {
      return new ConfirmedMoveDto(
          move.seq(),
          move.player(),
          CellDto.of(move.cell()),
          move.confirmedAt(),
          MoveOriginDto.of(move.origin()));
    }
  }

  /** Also the payload of the {@code errored} event. */
  public record SessionErrorDto(ErrorReason.Kind kind, String message, String rule) {
    public static SessionErrorDto of(ErrorReason reason) {
      return reason == null
          ? null
          : new SessionErrorDto(reason.kind(), reason.message(), reason.rule());
    }
  }

  public static SessionDetailsDto of(Session s) {
    return new SessionDetailsDto(
        s.id(),
        s.strategyX().value(),
        nameOf(s.languageModelX()),
        s.strategyO().value(),
        nameOf(s.languageModelO()),
        s.state(),
        s.gameId(),
        s.lastBoard().marks(),
        s.gameStatus(),
        s.winner(),
        CellDto.of(s.winningLine()),
        s.confirmedMoves().stream().map(ConfirmedMoveDto::of).toList(),
        SessionErrorDto.of(s.error()),
        s.startedAt(),
        s.endedAt());
  }

  private static String nameOf(LanguageModelName name) {
    return name == null ? null : name.value();
  }
}
