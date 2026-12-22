package com.tictactoe.session.page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** SCR-02 errored states and SCR-03 (session unavailable). */
class ErrorsPageTest extends PageTestBase {

  private static final String UNAVAILABLE =
      "This game can't be shown. It may have expired, or the link may be wrong.";

  @BeforeEach
  void catalog() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG);
  }

  private ScriptedSessionServer.Stream follow(String id) throws InterruptedException {
    page.navigate(server.url("/?session=" + id));
    return server.nextStream();
  }

  @Test
  void engineUnavailableMidGameKeepsTheLastConfirmedBoardAndClosesTheStream() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);
    stream.move(1, "X", 1, 1, "IN_PROGRESS");
    stream.move(2, "O", 0, 0, "IN_PROGRESS");

    stream.send(
        "event: errored\ndata: {\"kind\":\"ENGINE_UNAVAILABLE\",\"message\":\"The game engine is unavailable.\",\"rule\":null}");

    assertThat(page.locator("#session-notice")).hasText("The game engine is unavailable.");
    assertThat(page.locator("#session-notice")).hasAttribute("role", "alert");
    assertThat(page.locator("#sim-line")).hasText("Simulation: errored");
    assertThat(page.locator("#game-line")).hasText("Game: In progress");
    assertThat(cell(1, 1)).hasText("X");
    assertThat(cell(0, 0)).hasText("O");
    assertThat(page.locator("#moves li")).hasCount(2);
    stream.close();
    assertThat(server.noStreamWithin(1500)).as("no reconnect after errored").isTrue();
  }

  @Test
  void engineDownAtStartGoesFromWaitingToUnavailableWithAnEmptyBoard() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);
    assertThat(page.locator("#moves li")).hasText("Waiting for the first move…");

    stream.send(
        "event: errored\ndata: {\"kind\":\"ENGINE_UNAVAILABLE\",\"message\":\"The game engine is unavailable.\",\"rule\":null}");

    assertThat(page.locator("#session-notice")).hasText("The game engine is unavailable.");
    assertThat(page.locator("#board .cell:not(:empty)")).hasCount(0);
    assertThat(page.locator("#moves li:not(.placeholder)")).hasCount(0);
  }

  @Test
  void aLostGameIsNamedAndNeverCalledNotFound() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);
    stream.move(1, "X", 1, 1, "IN_PROGRESS");

    stream.send(
        "event: errored\ndata: {\"kind\":\"GAME_LOST\",\"message\":\"The game engine lost this game.\",\"rule\":null}");

    assertThat(page.locator("#session-notice")).hasText("The game engine lost this game.");
    assertThat(page.locator("body"))
        .not()
        .containsText(Pattern.compile("not found", Pattern.CASE_INSENSITIVE));
  }

  @Test
  void aRefusalNamesTheBrokenRule() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);
    stream.move(1, "X", 1, 1, "IN_PROGRESS");

    stream.send(
        "event: errored\ndata: {\"kind\":\"RULE_REFUSED\",\"message\":\"That cell is already taken.\","
            + "\"rule\":\"urn:tictactoe:problem:cell-occupied\"}");

    assertThat(page.locator("#session-notice")).hasText("That cell is already taken.");
    assertThat(cell(1, 1)).hasText("X");
  }

  @ParameterizedTest
  @ValueSource(strings = {S2, "not-a-uuid", "00000000-0000-4000-8000-00000000dead"})
  void anUnknownLinkShowsTheSingleUnavailableViewWithNoSessionData(String id) {
    server.refuseStream(id);

    page.navigate(server.url("/?session=" + id));

    assertThat(page.locator("#unavailable .notice")).hasText(UNAVAILABLE);
    assertThat(page.locator("#board")).isHidden();
    assertThat(page.locator("#moves-panel")).isHidden();
    assertThat(page.locator("#controls")).isHidden();
    assertThat(page.locator("body")).not().containsText(id);
    assertThat(page.locator("body")).not().containsText("Connection lost");
  }

  @Test
  void startANewGameClearsTheLinkAndShowsTheStartControls() {
    server.refuseStream(S2);
    page.navigate(server.url("/?session=" + S2));
    assertThat(page.locator("#unavailable")).isVisible();

    page.locator("#new-game").click();

    assertThat(page).not().hasURL(Pattern.compile(".*session=.*"));
    assertThat(page.locator("#unavailable")).isHidden();
    assertThat(page.locator("#controls")).isVisible();
    assertThat(page.locator("#board")).isVisible();
    assertThat(page.locator("#strategyX")).hasValue("rule-based");
    assertThat(page.locator("#status")).hasText("Choose a strategy for X and O, then press Start.");
    assertThat(startButton()).isEnabled();
  }

  @Test
  void aStartAfterAnErroredSessionClearsTheOldReason() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);
    stream.send(
        "event: errored\ndata: {\"kind\":\"GAME_LOST\",\"message\":\"The game engine lost this game.\",\"rule\":null}");
    assertThat(page.locator("#session-notice")).isVisible();
    acceptStart(S2);

    startButton().click();
    server.nextStream();

    assertThat(page.locator("#session-notice")).isHidden();
    assertThat(page.locator("#sim-line")).hasText("Simulation: running");
    assertThat(server.requests()).anyMatch(r -> r.path().endsWith(S2 + "/start"));
  }
}
