package com.tictactoe.engine.app;

import com.tictactoe.engine.domain.Game;
import com.tictactoe.engine.domain.GameNotFoundException;
import java.util.UUID;

/** The engine's view of one game. */
public class GetGame {

  private final GameRepository games;

  public GetGame(GameRepository games) {
    this.games = games;
  }

  public Game execute(UUID gameId) {
    return games.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
  }
}
