package com.tictactoe.engine.config;

import com.tictactoe.engine.adapters.out.memory.InMemoryGameRepository;
import com.tictactoe.engine.app.CreateGame;
import com.tictactoe.engine.app.GameRepository;
import com.tictactoe.engine.app.GetGame;
import com.tictactoe.engine.app.SubmitMove;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the engine's use cases. Plain classes, constructor injection only. */
@Configuration
public class EngineConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  GameRepository gameRepository() {
    return new InMemoryGameRepository();
  }

  @Bean
  CreateGame createGame(GameRepository games, Clock clock) {
    return new CreateGame(games, clock);
  }

  @Bean
  SubmitMove submitMove(GameRepository games, Clock clock) {
    return new SubmitMove(games, clock);
  }

  @Bean
  GetGame getGame(GameRepository games) {
    return new GetGame(games);
  }
}
