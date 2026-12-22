package com.tictactoe.session.page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** SCR-02: following a session live — replay, live moves, result, reconnect. */
class LiveViewPageTest extends PageTestBase {

  private static final String WIN_LINE =
      "[{\"row\":0,\"col\":0},{\"row\":0,\"col\":1},{\"row\":0,\"col\":2}]";

  @BeforeEach
  void catalog() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG);
  }

  private ScriptedSessionServer.Stream follow(String id) throws InterruptedException {
    page.navigate(server.url("/?session=" + id));
    return server.nextStream();
  }

  private void xWinsTopRow(ScriptedSessionServer.Stream stream) {
    stream.move(1, "X", 0, 0, "IN_PROGRESS");
    stream.move(2, "O", 1, 1, "IN_PROGRESS");
    stream.move(3, "X", 0, 1, "IN_PROGRESS");
    stream.move(4, "O", 2, 1, "IN_PROGRESS");
    stream.move(5, "X", 0, 2, "WON");
    stream.send(
        "event: finished\ndata: {\"gameStatus\":\"WON\",\"winner\":\"X\",\"winningLine\":"
            + WIN_LINE
            + "}");
  }

  @Test
  void connectingThenWaitingForTheFirstMove() throws Exception {
    CountDownLatch open = server.holdStreams();
    page.navigate(server.url("/?session=" + S1));

    assertThat(page.locator("#status")).hasText("Connecting…");

    open.countDown();
    server.nextStream();

    assertThat(page.locator("#status")).isHidden();
    assertThat(page.locator("#game-line")).hasText("Game: In progress");
    assertThat(page.locator("#sim-line")).hasText("Simulation: running");
    assertThat(page.locator("#moves li")).hasText("Waiting for the first move…");
    assertThat(server.requests("POST", "/api/v1/sessions")).isEmpty();
  }

  @Test
  void eachMoveFillsItsCellAndTheLogInOrderAndDuplicatesAreIgnored() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);

    stream.move(1, "X", 1, 1, "IN_PROGRESS");
    stream.move(2, "O", 0, 0, "IN_PROGRESS");
    stream.move(1, "X", 1, 1, "IN_PROGRESS");

    assertThat(cell(1, 1)).hasText("X");
    assertThat(cell(0, 0)).hasText("O");
    assertThat(page.locator("#moves li"))
        .hasText(new String[] {"#1 X → row 2, col 2", "#2 O → row 1, col 1"});
    assertThat(page.locator("#moves")).hasAttribute("aria-live", "polite");
    assertThat(page.locator("#game-line")).hasText("Game: In progress");
  }

  @Test
  void aWinHighlightsTheLineNamesTheWinnerAndClosesTheStream() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);

    xWinsTopRow(stream);

    assertThat(page.locator("#game-line")).hasText("Game: X won");
    assertThat(page.locator("#sim-line")).hasText("Simulation: finished");
    assertThat(page.locator("#board .cell--win")).hasCount(3);
    assertThat(cell(0, 2)).hasClass(Pattern.compile(".*cell--win.*"));
    assertThat(cell(1, 1)).not().hasClass(Pattern.compile(".*cell--win.*"));
    stream.move(6, "O", 2, 2, "IN_PROGRESS"); // nothing may be drawn after the end
    stream.close();
    assertThat(server.noStreamWithin(1500)).as("no reconnect after finished").isTrue();
    assertThat(cell(2, 2)).hasText("");
  }

  @Test
  void theWinningMoveNamesTheWinnerBeforeFinishedArrives() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);

    stream.move(1, "X", 0, 0, "IN_PROGRESS");
    stream.move(2, "O", 1, 1, "IN_PROGRESS");
    stream.move(3, "X", 0, 1, "IN_PROGRESS");
    stream.move(4, "O", 2, 1, "IN_PROGRESS");
    stream.move(5, "X", 0, 2, "WON");

    assertThat(cell(0, 2)).hasText("X");
    assertThat(page.locator("#game-line")).hasText("Game: X won");
  }

  @Test
  void aDrawSaysSoWithoutAHighlight() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);
    int[][] cells = {{0, 0}, {0, 1}, {0, 2}, {1, 1}, {1, 0}, {1, 2}, {2, 1}, {2, 0}, {2, 2}};
    for (int i = 0; i < 9; i++) {
      stream.move(
          i + 1, i % 2 == 0 ? "X" : "O", cells[i][0], cells[i][1], i == 8 ? "DRAW" : "IN_PROGRESS");
    }
    stream.send(
        "event: finished\ndata: {\"gameStatus\":\"DRAW\",\"winner\":null,\"winningLine\":null}");

    assertThat(page.locator("#game-line")).hasText("Game: Draw");
    assertThat(page.locator("#sim-line")).hasText("Simulation: finished");
    assertThat(page.locator("#board .cell--win")).hasCount(0);
    assertThat(page.locator("#moves li")).hasCount(9);
  }

  @Test
  void aDroppedConnectionShowsReconnectingKeepsTheBoardAndFillsTheGap() throws Exception {
    ScriptedSessionServer.Stream first = follow(S1);
    first.send("retry: 200");
    first.move(1, "X", 1, 1, "IN_PROGRESS");
    first.move(2, "O", 0, 0, "IN_PROGRESS");
    assertThat(page.locator("#moves li")).hasCount(2);

    first.close();

    assertThat(page.locator("#conn-line")).hasText("Connection lost — reconnecting…");
    assertThat(cell(1, 1)).hasText("X");
    assertThat(page.locator("#sim-line")).hasText("Simulation: running");
    ScriptedSessionServer.Stream second = server.nextStream();
    assertThat(second.lastEventId).isEqualTo("2");
    second.move(3, "X", 2, 2, "IN_PROGRESS");
    assertThat(page.locator("#conn-line")).isHidden();
    assertThat(page.locator("#moves li")).hasCount(3);
    assertThat(server.requests("POST", "/api/v1/sessions")).isEmpty();
  }

  @Test
  void aReloadAfterTheEndShowsTheFinalViewAndNeverStartsAgain() throws Exception {
    ScriptedSessionServer.Stream stream = follow(S1);
    xWinsTopRow(stream); // the server replays everything, then the terminal event

    assertThat(page.locator("#game-line")).hasText("Game: X won");
    assertThat(page.locator("#moves li")).hasCount(5);
    assertThat(server.requests("POST", "/api/v1/sessions")).isEmpty();
  }

  @Test
  void startingAgainSwitchesToTheNewSessionAndIgnoresTheOldOne() throws Exception {
    ScriptedSessionServer.Stream a = follow(S1);
    a.move(1, "X", 1, 1, "IN_PROGRESS");
    assertThat(cell(1, 1)).hasText("X");
    acceptStart(S2);

    startButton().click();

    ScriptedSessionServer.Stream b = server.nextStream();
    assertThat(b.path).isEqualTo("/api/v1/sessions/" + S2 + "/events");
    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S2));
    assertThat(cell(1, 1)).hasText("");
    assertThat(page.locator("#moves li")).hasText("Waiting for the first move…");
    a.move(2, "O", 0, 0, "IN_PROGRESS");
    b.move(1, "X", 2, 2, "IN_PROGRESS");
    assertThat(cell(2, 2)).hasText("X");
    assertThat(cell(0, 0)).hasText("");
  }

  @Test
  void aRefusedStartKeepsFollowingTheCurrentSession() throws Exception {
    ScriptedSessionServer.Stream a = follow(S1);
    a.move(1, "X", 1, 1, "IN_PROGRESS");
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        problem(422, "session.limit_reached", "Too many games are running. Try again shortly."));
    assertThat(startButton()).isEnabled();

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText("Too many games are running. Try again shortly.");
    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    a.move(2, "O", 0, 0, "IN_PROGRESS");
    assertThat(cell(0, 0)).hasText("O");
    assertThat(page.locator("#sim-line")).hasText("Simulation: running");
  }
}
