package com.tictactoe.session.adapters.in.web.dto;

import com.tictactoe.session.app.FeedEvent;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.Player;
import java.util.List;

/** {@code event: finished} payload (events.md). */
public record FinishedEventDto(GameStatus gameStatus, Player winner, List<CellDto> winningLine) {

  public static FinishedEventDto of(FeedEvent.Finished finished) {
    return new FinishedEventDto(
        finished.gameStatus(), finished.winner(), CellDto.of(finished.winningLine()));
  }
}
