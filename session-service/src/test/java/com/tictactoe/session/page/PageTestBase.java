package com.tictactoe.session.page;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;

/** One headless Chromium per test class, a fresh page and scripted server per test. */
abstract class PageTestBase {

  static final String S1 = "00000000-0000-4000-8000-0000000000b1";
  static final String S2 = "00000000-0000-4000-8000-0000000000b2";
  static final String CATALOG = "{\"strategies\":[\"random\",\"rule-based\"]}";

  static Playwright playwright;
  static Browser browser;

  BrowserContext context;
  Page page;
  ScriptedSessionServer server;

  @BeforeAll
  static void launchBrowser() {
    PlaywrightAssertions.setDefaultAssertionTimeout(5_000);
    playwright = Playwright.create();
    browser = playwright.chromium().launch();
  }

  @AfterAll
  static void closeBrowser() {
    browser.close();
    playwright.close();
  }

  @BeforeEach
  void openPage() throws Exception {
    server = new ScriptedSessionServer();
    context = browser.newContext();
    context.setDefaultTimeout(5_000);
    page = context.newPage();
  }

  @AfterEach
  void closePage() {
    context.close();
    server.close();
  }

  static String session(String id, String state) {
    return ("{\"id\":\"%s\",\"strategyX\":\"rule-based\",\"strategyO\":\"random\",\"state\":\"%s\","
            + "\"gameId\":null,\"board\":[\"EMPTY\",\"EMPTY\",\"EMPTY\",\"EMPTY\",\"EMPTY\",\"EMPTY\","
            + "\"EMPTY\",\"EMPTY\",\"EMPTY\"],\"gameStatus\":\"IN_PROGRESS\",\"winner\":null,"
            + "\"winningLine\":null,\"moves\":[],\"error\":null}")
        .formatted(id, state);
  }

  static String problem(int status, String code, String detail) {
    return "{\"type\":\"urn:tictactoe:problem:x\",\"title\":\"t\",\"status\":%d,\"detail\":\"%s\",\"code\":\"%s\"}"
        .formatted(status, detail, code);
  }

  /** Scripts a successful Start of session {@code id} (create 201, start 202). */
  void acceptStart(String id) {
    server.answer("POST", "/api/v1/sessions", 201, session(id, "CREATED"));
    server.answer("POST", "/api/v1/sessions/" + id + "/start", 202, session(id, "RUNNING"));
  }

  Locator cell(int row, int col) {
    return page.locator("#board .cell").nth(row * 3 + col);
  }

  Locator startButton() {
    return page.locator("#start");
  }
}
