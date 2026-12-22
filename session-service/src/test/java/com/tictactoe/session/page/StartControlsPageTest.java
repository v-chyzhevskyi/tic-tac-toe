package com.tictactoe.session.page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** SCR-01: strategy pickers and Start (create, then start). */
class StartControlsPageTest extends PageTestBase {

  @Test
  void loadingThenDefaultWithThePreselectedStrategies() {
    CountDownLatch release = server.answerLater("GET", "/api/v1/strategies", 200, CATALOG);
    page.navigate(server.url("/"));

    assertThat(page.locator("#strategyX")).isDisabled();
    assertThat(page.locator("#strategyO")).isDisabled();
    assertThat(startButton()).isDisabled();
    assertThat(page.locator("#status")).hasText("Loading strategies…");

    release.countDown();

    assertThat(page.locator("#strategyX")).hasValue("rule-based");
    assertThat(page.locator("#strategyO")).hasValue("random");
    assertThat(startButton()).isEnabled();
    assertThat(startButton()).hasText("Start Simulation");
    assertThat(page.locator("#status")).hasText("Choose a strategy for X and O, then press Start.");
    assertThat(page.locator("label[for=strategyX]")).isVisible();
    assertThat(page.locator("#board .cell")).hasCount(9);
  }

  @Test
  void aPreselectionThatIsNotOfferedFallsBackToTheFirstEntry() {
    server.answer("GET", "/api/v1/strategies", 200, "{\"strategies\":[\"alpha\",\"beta\"]}");
    page.navigate(server.url("/"));

    assertThat(page.locator("#strategyX")).hasValue("alpha");
    assertThat(page.locator("#strategyO")).hasValue("alpha");
  }

  @Test
  void startCreatesThenStartsAndWritesTheLinkOnlyAfterBoth() throws Exception {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG);
    server.answer("POST", "/api/v1/sessions", 201, session(S1, "CREATED"));
    CountDownLatch start =
        server.answerLater(
            "POST", "/api/v1/sessions/" + S1 + "/start", 202, session(S1, "RUNNING"));
    page.navigate(server.url("/"));

    startButton().click();

    assertThat(startButton()).hasText("Starting…");
    assertThat(startButton()).isDisabled();
    assertThat(page.locator("#strategyX")).isDisabled();
    assertThat(page.locator("#sim-line")).hasText("Simulation: created");
    assertThat(page).not().hasURL(Pattern.compile(".*session=.*"));

    start.countDown();

    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(startButton()).isEnabled();
    assertThat(startButton()).hasText("Start Simulation");
    var create = server.requests("POST", "/api/v1/sessions").getFirst();
    assertThat(create.path()).isEqualTo("/api/v1/sessions");
    assertThat(create.body()).isEqualTo("{\"strategyX\":\"rule-based\",\"strategyO\":\"random\"}");
    assertThat(server.requests("POST", "/api/v1/sessions/" + S1 + "/start")).hasSize(1);
  }

  @Test
  void anUnknownStrategyShowsTheOfferedListRefillsThePickersAndStartsNothing() {
    server.answer(
        "GET", "/api/v1/strategies", 200, "{\"strategies\":[\"random\",\"rule-based\",\"old\"]}");
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        "{\"type\":\"urn:tictactoe:problem:unknown-strategy\",\"title\":\"Unknown strategy\","
            + "\"status\":422,\"detail\":\"That strategy is not offered. Available strategies: random, rule-based.\","
            + "\"code\":\"session.unknown_strategy\",\"availableStrategies\":[\"random\",\"rule-based\"]}");
    page.navigate(server.url("/"));
    page.locator("#strategyX").selectOption("old");

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText("That strategy is not offered. Available strategies: random, rule-based.");
    assertThat(page.locator("#start-notice")).hasAttribute("role", "alert");
    assertThat(page.locator("#strategyX option")).hasCount(2);
    assertThat(startButton()).isEnabled();
    assertThat(page).not().hasURL(Pattern.compile(".*session=.*"));
    assertThat(server.requests("POST", "/api/v1/sessions/")).isEmpty();
  }

  @Test
  void theLimitRefusalTellsTheViewerToTryAgainShortly() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG);
    server.answer(
        "POST",
        "/api/v1/sessions",
        422,
        problem(422, "session.limit_reached", "Too many games are running. Try again shortly."));
    page.navigate(server.url("/"));

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText("Too many games are running. Try again shortly.");
    assertThat(startButton()).isEnabled();
    assertThat(page).not().hasURL(Pattern.compile(".*session=.*"));
  }

  @Test
  void aFailedStartAfterASuccessfulCreateDoesNotWriteTheLink() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG);
    server.answer("POST", "/api/v1/sessions", 201, session(S1, "CREATED"));
    server.answer(
        "POST",
        "/api/v1/sessions/" + S1 + "/start",
        409,
        problem(409, "session.already_started", "A session plays its game only once."));
    page.navigate(server.url("/"));

    startButton().click();

    assertThat(page.locator("#start-notice"))
        .hasText("Couldn't start the game. A session plays its game only once.");
    assertThat(startButton()).isEnabled();
    assertThat(page).not().hasURL(Pattern.compile(".*session=.*"));
  }

  @Test
  void strategiesThatCannotBeLoadedLeaveStartDisabled() {
    server.answer("GET", "/api/v1/strategies", 500, problem(500, "x.y", "boom"));
    page.navigate(server.url("/"));

    assertThat(page.locator("#start-notice")).hasText("Couldn't start the game.");
    assertThat(startButton()).isDisabled();
  }

  @Test
  void aDoubleClickStartsOneSession() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG);
    CountDownLatch create =
        server.answerLater("POST", "/api/v1/sessions", 201, session(S1, "CREATED"));
    server.answer("POST", "/api/v1/sessions/" + S1 + "/start", 202, session(S1, "RUNNING"));
    page.navigate(server.url("/"));
    assertThat(startButton()).isEnabled();

    startButton().dblclick(new com.microsoft.playwright.Locator.DblclickOptions().setForce(true));
    create.countDown();

    assertThat(page).hasURL(Pattern.compile(".*\\?session=" + S1));
    assertThat(server.requests("POST", "/api/v1/sessions"))
        .filteredOn(r -> r.path().equals("/api/v1/sessions"))
        .hasSize(1);
  }

  @Test
  void cellsAreNotControlsAndClickingThemSendsNothing() {
    server.answer("GET", "/api/v1/strategies", 200, CATALOG);
    page.navigate(server.url("/"));
    assertThat(startButton()).isEnabled();
    int before = server.requests().size();

    cell(1, 1).click();

    assertThat(page.locator("#board button, #board [tabindex], #board a, #board input"))
        .hasCount(0);
    assertThat(cell(1, 1)).hasText("");
    assertThat(server.requests()).hasSize(before);
    assertThat(page.locator("text=/place a move/i")).hasCount(0);
  }
}
