package com.tictactoe.engine.adapters.in.web;

import com.tictactoe.engine.domain.AppliedMove;
import com.tictactoe.engine.domain.Cell;
import com.tictactoe.engine.domain.Game;
import com.tictactoe.engine.domain.GameStatus;
import com.tictactoe.engine.domain.Mark;
import com.tictactoe.engine.domain.MoveConfirmation;
import com.tictactoe.engine.domain.Player;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The engine's wire shapes (its own copies, ADR-0002) and their mapping from domain records. */
final class GameDtos {

  private GameDtos() {}

  /**
   * As submitted. Boxed so a missing field is detectable; the cell is unbounded on purpose. Without
   * a {@code seq} it is the game's next move.
   */
  record MoveSubmission(Integer seq, Player player, CellInput cell) {}

  record CellInput(Integer row, Integer col) {}

  record CellDto(int row, int col) {
    static CellDto of(Cell cell) {
      return new CellDto(cell.row(), cell.col());
    }
  }

  record AppliedMoveDto(int seq, Player player, CellDto cell) {
    static AppliedMoveDto of(AppliedMove move) {
      return new AppliedMoveDto(move.seq(), move.player(), CellDto.of(move.cell()));
    }
  }

  record GameDto(
      UUID id,
      List<Mark> board,
      GameStatus status,
      Player winner,
      List<CellDto> winningLine,
      List<AppliedMoveDto> moves) {
    static GameDto of(Game game) {
      return new GameDto(
          game.id(),
          game.board().marks(),
          game.status(),
          game.winner(),
          cells(game.winningLine()),
          game.moves().stream().map(AppliedMoveDto::of).toList());
    }
  }

  record MoveConfirmationDto(
      UUID gameId,
      int seq,
      Player player,
      CellDto cell,
      List<Mark> board,
      GameStatus status,
      Player winner,
      List<CellDto> winningLine,
      Instant appliedAt) {
    static MoveConfirmationDto of(MoveConfirmation c) {
      return new MoveConfirmationDto(
          c.gameId(),
          c.seq(),
          c.player(),
          CellDto.of(c.cell()),
          c.board().marks(),
          c.status(),
          c.winner(),
          cells(c.winningLine()),
          c.appliedAt());
    }
  }

  private static List<CellDto> cells(List<Cell> cells) {
    return cells == null ? null : cells.stream().map(CellDto::of).toList();
  }
}
