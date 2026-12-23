package com.tictactoe.session.adapters.in.web.dto;

import com.tictactoe.session.app.FeedEvent;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.Player;
import java.time.Instant;

/** {@code event: move} payload (events.md). */
public record MoveEventDto(
    int seq,
    Player player,
    CellDto cell,
    GameStatus gameStatus,
    Instant confirmedAt,
    MoveOriginDto origin) {

  public static MoveEventDto of(FeedEvent.Move move) {
    return new MoveEventDto(
        move.move().seq(),
        move.move().player(),
        CellDto.of(move.move().cell()),
        move.gameStatus(),
        move.move().confirmedAt(),
        MoveOriginDto.of(move.move().origin()));
  }
}
