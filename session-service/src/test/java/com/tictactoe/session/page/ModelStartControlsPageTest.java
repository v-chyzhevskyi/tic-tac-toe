package com.tictactoe.session.page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** SCR-01 with the model strategy: language model pickers, the no-key state and four refusals. */
class ModelStartControlsPageTest extends PageTestBase {

  private void loadWithKey() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG_WITH_KEY);
    page.navigate(server.url("/"));
    assertThat(startButton()).isEnabled();
  }

  private String createBody() {
    return server.requests("POST", "/api/v1/sessions").stream()
        .filter(r -> r.path().equals("/api/v1/sessions"))
        .reduce((a, b) -> b)
        .orElseThrow()
        .body();
  }

  @Test
  void choosingTheModelStrategyShowsItsLanguageModelsWithTheDefaultPreselected() {
    loadWithKey();
    assertThat(page.locator("#languageModelX")).isHidden();
    assertThat(page.locator("#languageModelO")).isHidden();

    page.locator("#strategyX").selectOption("model");

    assertThat(page.locator("#languageModelX")).isVisible();
    assertThat(page.locator("label[for=languageModelX]")).hasText("X model:");
    assertThat(page.locator("#languageModelX option"))
        .hasText(new String[] {"test/model-a", "test/model-b"});
    assertThat(page.locator("#languageModelX")).hasValue("test/model-b");
    assertThat(page.locator("#languageModelO")).isHidden();
    assertThat(page.locator("#status")).hasText("Choose a strategy for X and O, then press Start.");
  }

  @Test
  void startSendsALanguageModelOnlyForModelPlayers() {
    loadWithKey();
    acceptStart(S1);
    page.locator("#strategyX").selectOption("model");
    page.locator("#languageModelX").selectOption("test/model-a");
    page.locator("#strategyO").selectOption("model");

    startButton().click();

    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(createBody())
        .isEqualTo(
            "{\"strategyX\":\"model\",\"strategyO\":\"model\","
                + "\"languageModelX\":\"test/model-a\",\"languageModelO\":\"test/model-b\"}");
  }

  @Test
  void switchingAwayFromModelHidesThePickerAndDropsItsValue() {
    loadWithKey();
    acceptStart(S1);
    page.locator("#strategyX").selectOption("model");
    assertThat(page.locator("#languageModelX")).isVisible();

    page.locator("#strategyX").selectOption("random");
    startButton().click();

    assertThat(page.locator("#languageModelX")).isHidden();
    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(createBody()).isEqualTo("{\"strategyX\":\"random\",\"strategyO\":\"random\"}");
  }

  @Test
  void withoutAKeyTheModelStrategyIsADisabledOptionWithTheReason() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG_NO_KEY);
    page.navigate(server.url("/"));
    assertThat(startButton()).isEnabled();

    for (String picker : new String[] {"#strategyX", "#strategyO"}) {
      assertThat(page.locator(picker + " option"))
          .hasText(new String[] {"random", "rule-based", "model (unavailable)"});
      assertThat(page.locator(picker + " option[value=model]")).isDisabled();
    }
    assertThat(page.locator("#strategyX")).hasValue("rule-based");
    assertThat(page.locator("#model-status"))
        .hasText("Model strategy unavailable: No model provider key is configured.");
    assertThat(page.locator("#languageModelX")).isHidden();
    assertThat(page.locator("#languageModelO")).isHidden();
  }

  @Test
  void startingDisablesTheLanguageModelPickersToo() {
    loadWithKey();
    CountDownLatch create =
        server.answerLater("POST", "/api/v1/sessions", 201, session(S1, "CREATED"));
    server.answer("POST", "/api/v1/sessions/" + S1 + "/start", 202, session(S1, "RUNNING"));
    page.locator("#strategyX").selectOption("model");

    startButton().click();

    assertThat(page.locator("#languageModelX")).isDisabled();
    assertThat(page.locator("#strategyX")).isDisabled();
    assertThat(startButton()).hasText("Starting…");
    create.countDown();
    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(page.locator("#languageModelX")).isEnabled();
  }

  @Test
  void aNotOfferedRefusalRefillsThePickersKeepingStillOfferedValues() {
    loadWithKey();
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        "{\"type\":\"urn:tictactoe:problem:language-model-not-offered\","
            + "\"title\":\"Language model not offered\",\"status\":422,"
            + "\"detail\":\"Choose an offered language model for each model player. Offered:"
            + " test/model-c, test/model-b.\",\"code\":\"session.language_model_not_offered\","
            + "\"availableLanguageModels\":[\"test/model-c\",\"test/model-b\"]}");
    page.locator("#strategyX").selectOption("model"); // keeps test/model-b, still offered
    page.locator("#strategyO").selectOption("model");
    page.locator("#languageModelO").selectOption("test/model-a"); // no longer offered

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText(
            "Choose an offered language model for each model player. Offered: test/model-c,"
                + " test/model-b.");
    assertThat(page.locator("#languageModelX option"))
        .hasText(new String[] {"test/model-c", "test/model-b"});
    assertThat(page.locator("#languageModelX")).hasValue("test/model-b");
    assertThat(page.locator("#languageModelO")).hasValue("test/model-c");
    assertThat(startButton()).isEnabled();
    assertThat(server.requests("POST", "/api/v1/sessions/")).isEmpty();
  }

  @Test
  void aNotAllowedRefusalShowsItsDetail() {
    loadWithKey();
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        problem(
            422,
            "session.language_model_not_allowed",
            "A language model can be chosen only with the model strategy."));

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText("A language model can be chosen only with the model strategy.");
    assertThat(startButton()).isEnabled();
  }

  @Test
  void aModelUnavailableRefusalReloadsTheStrategiesIntoTheNoKeyState() {
    loadWithKey();
    page.locator("#strategyX").selectOption("model");
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        problem(422, "session.model_unavailable", "No model provider key is configured."));
    server.answer("GET", "/api/v1/strategies", 200, CATALOG_NO_KEY);

    startButton().click();

    assertThat(page.locator("#start-notice")).hasText("No model provider key is configured.");
    assertThat(page.locator("#strategyX option[value=model]")).isDisabled();
    assertThat(page.locator("#model-status"))
        .hasText("Model strategy unavailable: No model provider key is configured.");
    assertThat(page.locator("#languageModelX")).isHidden();
    assertThat(page.locator("#strategyX")).hasValue("rule-based");
    assertThat(startButton()).isEnabled();
    assertThat(server.requests("GET", "/api/v1/strategies")).hasSize(2);
  }

  @Test
  void aModelLimitRefusalKeepsTheChoices() {
    loadWithKey();
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        problem(
            422,
            "session.model_limit_reached",
            "Too many games with a language model are running. Try again shortly."));
    page.locator("#strategyX").selectOption("model");
    page.locator("#languageModelX").selectOption("test/model-a");

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText("Too many games with a language model are running. Try again shortly.");
    assertThat(page.locator("#strategyX")).hasValue("model");
    assertThat(page.locator("#languageModelX")).hasValue("test/model-a");
    assertThat(startButton()).isEnabled();
    assertThat(page).not().hasURL(Pattern.compile(".*session=.*"));
  }

  static Stream<Arguments> refusalsWhileFollowing() {
    return Stream.of(
        Arguments.of(
            "session.model_limit_reached",
            problem(
                422,
                "session.model_limit_reached",
                "Too many games with a language model are running. Try again shortly."),
            "Too many games with a language model are running. Try again shortly."),
        Arguments.of(
            "session.language_model_not_offered",
            "{\"type\":\"urn:tictactoe:problem:language-model-not-offered\","
                + "\"title\":\"Language model not offered\",\"status\":422,"
                + "\"detail\":\"Choose an offered language model for each model player. Offered:"
                + " test/model-c, test/model-b.\",\"code\":\"session.language_model_not_offered\","
                + "\"availableLanguageModels\":[\"test/model-c\",\"test/model-b\"]}",
            "Choose an offered language model for each model player. Offered: test/model-c,"
                + " test/model-b."),
        Arguments.of(
            "session.language_model_not_allowed",
            problem(
                422,
                "session.language_model_not_allowed",
                "A language model can be chosen only with the model strategy."),
            "A language model can be chosen only with the model strategy."));
  }

  /** AC-03, AC-14 on SCR-02: a refused Start never touches the session being followed. */
  @ParameterizedTest(name = "{0}")
  @MethodSource("refusalsWhileFollowing")
  void aModelRefusalWhileFollowingLeavesTheFollowedSessionUntouched(
      String code, String problemBody, String notice) throws Exception {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG_WITH_KEY);
    server.answer(
        "GET",
        "/api/v1/sessions/" + S1,
        200,
        session(S1, "RUNNING", "model", "test/model-a", "random", null));
    page.navigate(server.url("/?session=" + S1));
    ScriptedSessionServer.Stream stream = server.nextStream();
    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_200));
    stream.move(2, "O", 0, 0, "IN_PROGRESS", strategyOrigin());
    assertThat(page.locator("#moves li").last()).hasText("#3 X is thinking…");
    server.answer("POST", "/api/v1/sessions", 422, problemBody);
    page.locator("#strategyX").selectOption("model");
    page.locator("#languageModelX").selectOption("test/model-a");

    startButton().click();

    assertThat(page.locator("#start-notice")).hasText(notice);
    assertThat(startButton()).isEnabled();
    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(cell(1, 1)).hasText("X");
    assertThat(cell(0, 0)).hasText("O");
    assertThat(page.locator("#moves li"))
        .hasText(
            new String[] {
              "#1 X → row 2, col 2 model · 1 attempt · 1.2 s",
              "#2 O → row 1, col 1 strategy",
              "#3 X is thinking…"
            });
    assertThat(page.locator("#players-line")).hasText("Players: X model (test/model-a) · O random");
    if (code.equals("session.language_model_not_offered")) {
      assertThat(page.locator("#languageModelX option"))
          .hasText(new String[] {"test/model-c", "test/model-b"});
    }
    stream.move(3, "X", 2, 2, "IN_PROGRESS", model(1, 900));
    assertThat(cell(2, 2)).hasText("X");
  }

  /** While following, the status line belongs to the stream: a strategies reload leaves it. */
  @Test
  void aModelUnavailableRefusalWhileFollowingLeavesTheStatusLineAsItWas() throws Exception {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG_WITH_KEY);
    server.answer(
        "GET",
        "/api/v1/sessions/" + S1,
        200,
        session(S1, "RUNNING", "model", "test/model-a", "random", null));
    page.navigate(server.url("/?session=" + S1));
    ScriptedSessionServer.Stream stream = server.nextStream();
    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_200));
    assertThat(page.locator("#status")).isHidden();
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        problem(422, "session.model_unavailable", "No model provider key is configured."));
    server.answer("GET", "/api/v1/strategies", 200, CATALOG_NO_KEY);
    page.locator("#strategyX").selectOption("model");

    startButton().click();

    assertThat(page.locator("#start-notice")).hasText("No model provider key is configured.");
    assertThat(page.locator("#strategyX option[value=model]")).isDisabled();
    assertThat(startButton()).isEnabled();
    assertThat(page.locator("#status")).isHidden();
    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(cell(1, 1)).hasText("X");
  }

  @Test
  void anUnknownStrategyRefillReShowsTheModelStrategyWhenListed() {
    loadWithKey();
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        "{\"type\":\"urn:tictactoe:problem:unknown-strategy\",\"title\":\"Unknown strategy\","
            + "\"status\":422,\"detail\":\"That strategy is not offered. Available strategies:"
            + " random, rule-based, model.\",\"code\":\"session.unknown_strategy\","
            + "\"availableStrategies\":[\"random\",\"rule-based\",\"model\"]}");
    page.locator("#strategyX").selectOption("model");

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText("That strategy is not offered. Available strategies: random, rule-based, model.");
    assertThat(page.locator("#strategyX option"))
        .hasText(new String[] {"random", "rule-based", "model"});
    assertThat(page.locator("#strategyX option[value=model]")).isEnabled();
    assertThat(page.locator("#strategyX")).hasValue("model");
    assertThat(page.locator("#languageModelX")).isVisible();
  }
}
