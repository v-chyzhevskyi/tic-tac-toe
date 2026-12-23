package com.tictactoe.session.adapters.in.web.dto;

import com.tictactoe.session.domain.LanguageModelName;
import com.tictactoe.session.domain.StrategyName;
import com.tictactoe.session.domain.strategy.ModelAvailability;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.util.List;

/** {@code GET /api/v1/strategies}: the offered strategies and the model strategy's availability. */
public record StrategyCatalogDto(List<String> strategies, ModelStrategyDto modelStrategy) {

  /**
   * {@code unavailableReason} is set iff {@code available} is false; {@code languageModels} and
   * {@code defaultLanguageModel} iff it is true.
   */
  public record ModelStrategyDto(
      String id,
      boolean available,
      String unavailableReason,
      List<String> languageModels,
      String defaultLanguageModel) {}

  public static StrategyCatalogDto of(StrategyCatalog catalog) {
    ModelAvailability models = catalog.modelAvailability();
    ModelStrategyDto model =
        models.isAvailable()
            ? new ModelStrategyDto(
                StrategyName.MODEL.value(),
                true,
                null,
                models.offered().stream().map(LanguageModelName::value).toList(),
                models.defaultModel().value())
            : new ModelStrategyDto(
                StrategyName.MODEL.value(), false, models.unavailableReason(), null, null);
    return new StrategyCatalogDto(catalog.names(), model);
  }
}
