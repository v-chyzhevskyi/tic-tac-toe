package com.tictactoe.session.slice;

import com.tictactoe.session.app.LanguageModel;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** A language model adapter with a bug: every call throws, as our own code might. */
@TestConfiguration(proxyBeanMethods = false)
class FaultyLanguageModelConfig {

  @Bean
  @Primary
  LanguageModel faultyLanguageModel() {
    return (model, prompt) -> {
      throw new IllegalStateException("a bug in our own adapter");
    };
  }
}
