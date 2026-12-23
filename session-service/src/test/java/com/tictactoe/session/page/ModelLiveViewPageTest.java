package com.tictactoe.session.page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.assertions.LocatorAssertions;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** SCR-02 with model players: origin tags, the thinking row, the Players line, new errors. */
class ModelLiveViewPageTest extends PageTestBase {

  private static final LocatorAssertions.HasTextOptions WITHIN_500_MS =
      new LocatorAssertions.HasTextOptions().setTimeout(500);

  @BeforeEach
  void catalog() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG_WITH_KEY);
  }

  private ScriptedSessionServer.Stream follow(String details) throws InterruptedException {
    server.answer("GET", "/api/v1/sessions/" + S1, 200, details);
    page.navigate(server.url("/?session=" + S1));
    return server.nextStream();
  }

  private static String modelVsRandom() {
    return session(S1, "RUNNING", "model", "test/model-a", "random", null);
  }

  private com.microsoft.playwright.Locator row(int n) {
    return page.locator("#moves li:not(.placeholder)").nth(n - 1);
  }

  @Test
  void everyRowCarriesItsOriginTagAndFallbackIsNeverStyledAsModel() throws Exception {
    ScriptedSessionServer.Stream stream = follow(modelVsRandom());

    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_800));
    stream.move(2, "O", 2, 2, "IN_PROGRESS", strategyOrigin());
    stream.move(3, "X", 0, 0, "IN_PROGRESS", fallback(3, 10_000, "NO_ANSWER_IN_TIME"));

    assertThat(row(1)).hasText("#1 X → row 2, col 2 model · 1 attempt · 1.8 s");
    assertThat(row(2)).hasText("#2 O → row 3, col 3 strategy");
    assertThat(row(3))
        .hasText("#3 X → row 1, col 1 fallback · 3 attempts · 10.0 s · no answer in time");
    assertThat(row(1).locator(".origin-tag")).hasClass(Pattern.compile(".*origin-tag--model.*"));
    assertThat(row(2).locator(".origin-tag")).hasClass(Pattern.compile(".*origin-tag--strategy.*"));
    assertThat(row(3).locator(".origin-tag")).hasClass(Pattern.compile(".*origin-tag--fallback.*"));
    assertThat(row(3).locator(".origin-tag"))
        .not()
        .hasClass(Pattern.compile(".*origin-tag--model.*"));
  }

  @ParameterizedTest
  @CsvSource({
    "NO_USABLE_ANSWER, no usable answer",
    "PROVIDER_TEMPORARILY_UNAVAILABLE, the model provider was temporarily unavailable"
  })
  void eachFallbackReasonHasItsOwnWording(String reason, String wording) throws Exception {
    ScriptedSessionServer.Stream stream = follow(modelVsRandom());

    stream.move(1, "X", 0, 0, "IN_PROGRESS", fallback(2, 900, reason));

    assertThat(row(1)).hasText("#1 X → row 1, col 1 fallback · 2 attempts · 0.9 s · " + wording);
  }

  @Test
  void ownStartShowsXThinkingWithin500msAndAfterEachMoveWhenItsTurnComes() throws Exception {
    server.answer(
        "POST",
        "/api/v1/sessions",
        201,
        session(S1, "CREATED", "model", "test/model-a", "random", null));
    server.answer(
        "POST",
        "/api/v1/sessions/" + S1 + "/start",
        202,
        session(S1, "RUNNING", "model", "test/model-a", "random", null));
    page.navigate(server.url("/"));
    page.locator("#strategyX").selectOption("model");

    startButton().click();
    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(page.locator("#moves li.placeholder")).hasText("#1 X is thinking…", WITHIN_500_MS);
    assertThat(page.locator("#players-line")).hasText("Players: X model (test/model-a) · O random");

    ScriptedSessionServer.Stream stream = server.nextStream();
    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_200));
    assertThat(page.locator("#moves li.placeholder")).hasCount(0);
    stream.move(2, "O", 0, 0, "IN_PROGRESS", strategyOrigin());
    assertThat(page.locator("#moves li").last()).hasText("#3 X is thinking…", WITHIN_500_MS);
  }

  @Test
  void aNonModelFirstPlayerWaitsAndThePlayersLineNamesTheLanguageModel() throws Exception {
    follow(session(S1, "RUNNING", "random", null, "model", "test/model-b"));

    assertThat(page.locator("#moves li")).hasText("Waiting for the first move…");
    assertThat(page.locator("#players-line")).hasText("Players: X random · O model (test/model-b)");
  }

  @Test
  void modelAgainstModelAlternatesTheThinkingRow() throws Exception {
    ScriptedSessionServer.Stream stream =
        follow(session(S1, "RUNNING", "model", "test/model-a", "model", "test/model-b"));
    assertThat(page.locator("#moves li")).hasText("#1 X is thinking…");

    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 700));
    assertThat(page.locator("#moves li").last()).hasText("#2 O is thinking…", WITHIN_500_MS);
    stream.move(2, "O", 0, 0, "IN_PROGRESS", model(2, 1_400));
    assertThat(page.locator("#moves li").last()).hasText("#3 X is thinking…", WITHIN_500_MS);
    assertThat(page.locator("#moves li.placeholder")).hasCount(1);
  }

  @Test
  void aWinningMoveAndFinishedLeaveNoThinkingRow() throws Exception {
    ScriptedSessionServer.Stream stream =
        follow(session(S1, "RUNNING", "model", "test/model-a", "model", "test/model-b"));
    stream.move(1, "X", 0, 0, "WON", model(1, 500));

    assertThat(row(1)).isVisible();
    assertThat(page.locator("#moves li.placeholder")).hasCount(0);
    stream.send(
        "event: finished\ndata: {\"gameStatus\":\"WON\",\"winner\":\"X\",\"winningLine\":null}");
    assertThat(page.locator("#sim-line")).hasText("Simulation: finished");
    assertThat(page.locator("#moves li.placeholder")).hasCount(0);
  }

  @Test
  void aReplayedSeqIsIgnoredAndAReloadShowsTheSameTagsAndThinkingRow() throws Exception {
    ScriptedSessionServer.Stream stream = follow(modelVsRandom());
    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_800));
    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_800));
    stream.move(2, "O", 2, 2, "IN_PROGRESS", strategyOrigin());
    assertThat(page.locator("#moves li").last()).hasText("#3 X is thinking…");
    assertThat(page.locator("#moves li:not(.placeholder)")).hasCount(2);
    String before = page.locator("#moves").innerText();

    page.reload();
    ScriptedSessionServer.Stream replay = server.nextStream();
    replay.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_800));
    replay.move(2, "O", 2, 2, "IN_PROGRESS", strategyOrigin());

    assertThat(page.locator("#moves li").last()).hasText("#3 X is thinking…");
    assertThat(page.locator("#moves").innerText()).isEqualTo(before);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "PROVIDER_KEY_REFUSED | The model provider refused the key.",
        "PROVIDER_CREDIT_EXHAUSTED | The model provider credit is exhausted.",
        "PROVIDER_MODEL_UNAVAILABLE | The chosen language model is not available to this key.",
        "PROVIDER_FAILED | The model provider failed unexpectedly.",
        "STRATEGY_FAILED | The model strategy failed."
      })
  void aModelErrorShowsItsMessageAndFreezesTheLogWithNoThinkingRow(String kind, String message)
      throws Exception {
    ScriptedSessionServer.Stream stream = follow(modelVsRandom());
    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_800));
    stream.move(2, "O", 2, 2, "IN_PROGRESS", strategyOrigin());
    assertThat(page.locator("#moves li").last()).hasText("#3 X is thinking…");

    stream.errored(kind, message);

    assertThat(page.locator("#session-notice")).hasText(message);
    assertThat(page.locator("#sim-line")).hasText("Simulation: errored");
    assertThat(page.locator("#game-line")).hasText("Game: In progress");
    assertThat(page.locator("#moves li.placeholder")).hasCount(0);
    assertThat(page.locator("#moves li")).hasCount(2);
  }

  @Test
  void anEngineErrorDuringAModelGameStillNamesTheEngine() throws Exception {
    ScriptedSessionServer.Stream stream = follow(modelVsRandom());
    stream.move(1, "X", 1, 1, "IN_PROGRESS", fallback(3, 10_000, "NO_ANSWER_IN_TIME"));

    stream.errored("ENGINE_UNAVAILABLE", "The game engine is unavailable.");

    assertThat(page.locator("#session-notice")).hasText("The game engine is unavailable.");
    assertThat(page.locator("#moves li")).hasCount(1);
  }

  @Test
  void failedDetailsKeepTagsButDropThePlayersLineAndTheThinkingRow() throws Exception {
    server.answer(
        "GET", "/api/v1/sessions/" + S1, 500, problem(500, "session.internal_error", "x"));
    page.navigate(server.url("/?session=" + S1));
    ScriptedSessionServer.Stream stream = server.nextStream();

    stream.move(1, "X", 1, 1, "IN_PROGRESS", model(1, 1_800));

    assertThat(row(1)).hasText("#1 X → row 2, col 2 model · 1 attempt · 1.8 s");
    assertThat(page.locator("#players-line")).isHidden();
    assertThat(page.locator("#moves li.placeholder")).hasCount(0);
    assertThat(page.locator("#session-notice")).isHidden();
  }

  @Test
  void missingDetailsAreTheUnavailableView() throws Exception {
    server.answer(
        "GET",
        "/api/v1/sessions/" + S1,
        404,
        problem(
            404, "session.not_found", "This session does not exist or is no longer available."));
    page.navigate(server.url("/?session=" + S1));

    assertThat(page.locator("#unavailable")).isVisible();
    assertThat(page.locator("#controls")).isHidden();
  }
}
