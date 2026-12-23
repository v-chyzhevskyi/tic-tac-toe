package com.tictactoe.session.config;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Matches when {@code model.api-key} holds a non-blank value. The value itself goes nowhere. */
class ProviderKeyConfigured implements Condition {

  @Override
  public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
    return Binder.get(context.getEnvironment())
        .bind("model.api-key", String.class)
        .map(value -> !value.isBlank())
        .orElse(false);
  }
}
