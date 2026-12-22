package com.tictactoe.session.app;

import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Player;
import java.util.UUID;

/** Port to the game engine. Each call is exactly one attempt; retrying is the caller's job. */
public interface EnginePort {

  /**
   * {@link EngineOutcome.Created}, {@link EngineOutcome.Refused} or {@link
   * EngineOutcome.Unavailable}.
   */
  EngineOutcome createGame();

  /** Any outcome but {@link EngineOutcome.Created}. */
  EngineOutcome submitMove(UUID gameId, int seq, Player player, Cell cell);
}
