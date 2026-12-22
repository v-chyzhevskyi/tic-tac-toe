package com.tictactoe.session.adapters.out.engine;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Confirmation;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.Player;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** The session's own copies of the engine wire shapes (ADR-0002). */
final class EngineDtos {

  private EngineDtos() {}

  record GameDto(UUID id) {}

  record CellDto(Integer row, Integer col) {
    Cell toCell() {
      return new Cell(Objects.requireNonNull(row), Objects.requireNonNull(col));
    }
  }

  record MoveSubmissionDto(int seq, Player player, CellDto cell) {}

  record MoveConfirmationDto(
      UUID gameId,
      Integer seq,
      Player player,
      CellDto cell,
      List<Mark> board,
      GameStatus status,
      Player winner,
      List<CellDto> winningLine) {

    /** Throws when a required field is missing or out of shape. */
    Confirmation toConfirmation() {
      return new Confirmation(
          Objects.requireNonNull(seq, "seq"),
          Objects.requireNonNull(player, "player"),
          Objects.requireNonNull(cell, "cell").toCell(),
          new Board(Objects.requireNonNull(board, "board")),
          Objects.requireNonNull(status, "status"),
          winner,
          winningLine == null ? null : winningLine.stream().map(CellDto::toCell).toList());
    }
  }

  record ProblemDto(String type, String detail) {}
}
