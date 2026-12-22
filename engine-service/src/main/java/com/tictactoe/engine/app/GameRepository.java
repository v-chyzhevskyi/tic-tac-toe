package com.tictactoe.engine.app;

import com.tictactoe.engine.domain.Game;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** Port: where games live. Every change to one game is atomic. */
public interface GameRepository {

  void save(Game game);

  Optional<Game> findById(UUID id);

  /**
   * Atomically replaces the game with {@code change}'s result. Never inserts an absent id: an
   * unknown id throws {@link com.tictactoe.engine.domain.GameNotFoundException}. An exception
   * thrown by {@code change} leaves the game unchanged.
   */
  Game update(UUID id, UnaryOperator<Game> change);

  /**
   * Removes every game for which {@code expired} holds, re-checking it inside each game's atomic
   * step. Returns how many were removed.
   */
  int removeIf(Predicate<Game> expired);
}
