package com.tictactoe.engine.domain;

import java.util.UUID;

/** No game with this id exists (never created, or removed by retention). */
public final class GameNotFoundException extends RuntimeException {

  public GameNotFoundException(UUID gameId) {
    super("No game with id " + gameId, null, false, false);
  }
}
