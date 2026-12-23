package com.tictactoe.session.adapters.in.web;

import com.tictactoe.session.domain.MoveOrigin;
import com.tictactoe.session.domain.strategy.CatalogFixtures;
import com.tictactoe.session.domain.strategy.ProposedMove;
import com.tictactoe.session.domain.strategy.Strategy;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.util.Random;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * The model strategy offered, as config builds it with a key: test/model-a (default) and
 * test/model-b. Imported only where a test asks for it.
 */
@TestConfiguration(proxyBeanMethods = false)
class KeyedCatalogConfig {

  @Bean
  @Primary
  StrategyCatalog keyedCatalog() {
    Strategy idle =
        (board, me) -> new ProposedMove(board.emptyCells().getFirst(), MoveOrigin.strategy());
    return CatalogFixtures.withModels(new Random(1), idle, idle);
  }
}
