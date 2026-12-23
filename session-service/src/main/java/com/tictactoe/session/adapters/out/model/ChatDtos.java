package com.tictactoe.session.adapters.out.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/** The session's own copies of the provider's chat-completion request shapes (sad §2). */
final class ChatDtos {

  private ChatDtos() {}

  record ChatRequest(
      String model,
      List<Message> messages,
      @JsonProperty("response_format") ResponseFormat responseFormat,
      @JsonProperty("max_tokens") int maxTokens,
      Reasoning reasoning) {}

  /**
   * Together's switch for hybrid thinking models. Thinking stays off: a thinking model writes its
   * reasoning into {@code content} and spends {@code max_tokens} on it before any JSON.
   */
  record Reasoning(boolean enabled) {}

  static final Reasoning NO_REASONING = new Reasoning(false);

  record Message(String role, String content) {}

  record ResponseFormat(String type, @JsonProperty("json_schema") JsonSchema jsonSchema) {}

  record JsonSchema(String name, boolean strict, Schema schema) {}

  record Schema(
      String type,
      Map<String, Property> properties,
      List<String> required,
      boolean additionalProperties) {}

  record Property(String type, int minimum, int maximum) {}

  /** The strict answer form of ADR-0005: {"cell": integer 1..9} and no other property. */
  static final ResponseFormat CELL =
      new ResponseFormat(
          "json_schema",
          new JsonSchema(
              "cell",
              true,
              new Schema(
                  "object",
                  Map.of("cell", new Property("integer", 1, 9)),
                  List.of("cell"),
                  false)));
}
