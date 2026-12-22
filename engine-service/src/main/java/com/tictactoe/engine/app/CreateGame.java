package com.tictactoe.engine.app;

import com.tictactoe.engine.domain.Game;
import java.time.Clock;
import java.util.UUID;

/** Creates an empty game, X to move first. The engine owns the game id. */
public class CreateGame {

  private final GameRepository games;
  private final Clock clock;

  public CreateGame(GameRepository games, Clock clock) {
    this.games = games;
    this.clock = clock;
  }

  public Game execute() {
    Game game = Game.create(UUID.randomUUID(), clock.instant());
    games.save(game);
    return game;
  }
}
