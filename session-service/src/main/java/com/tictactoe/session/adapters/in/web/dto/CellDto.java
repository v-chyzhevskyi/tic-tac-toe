package com.tictactoe.session.adapters.in.web.dto;

import com.tictactoe.session.domain.Cell;
import java.util.List;

/** A board cell on the wire. */
public record CellDto(int row, int col) {

  public static CellDto of(Cell cell) {
    return new CellDto(cell.row(), cell.col());
  }

  public static List<CellDto> of(List<Cell> cells) {
    return cells == null ? null : cells.stream().map(CellDto::of).toList();
  }
}
