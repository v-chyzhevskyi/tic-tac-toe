package com.tictactoe.engine.adapters.out.memory;

import com.tictactoe.engine.app.GameRepository;
import com.tictactoe.engine.domain.Game;
import com.tictactoe.engine.domain.GameNotFoundException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** Games in a {@link ConcurrentHashMap}; each update is one atomic {@code computeIfPresent}. */
public class InMemoryGameRepository implements GameRepository {

  private final ConcurrentMap<UUID, Game> games = new ConcurrentHashMap<>();

  @Override
  public void save(Game game) {
    games.put(game.id(), game);
  }

  @Override
  public Optional<Game> findById(UUID id) {
    return Optional.ofNullable(games.get(id));
  }

  @Override
  public Game update(UUID id, UnaryOperator<Game> change) {
    Game updated = games.computeIfPresent(id, (key, game) -> change.apply(game));
    if (updated == null) {
      throw new GameNotFoundException(id);
    }
    return updated;
  }

  @Override
  public int removeIf(Predicate<Game> expired) {
    AtomicInteger removed = new AtomicInteger();
    for (UUID id : games.keySet()) {
      games.computeIfPresent(
          id,
          (key, game) -> {
            if (expired.test(game)) {
              removed.incrementAndGet();
              return null;
            }
            return game;
          });
    }
    return removed.get();
  }
}
