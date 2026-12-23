package com.tictactoe.session.adapters.out.engine;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import com.tictactoe.session.app.EngineOutcome;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Confirmation;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.Player;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;

class EngineClientTest {

  private static final UUID GAME = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
  private static final String MOVES = "/api/v1/games/" + GAME + "/moves";
  private static final String PROBLEM = "application/problem+json";

  private WireMockServer engine;
  private EngineClient client;

  @BeforeEach
  void start() {
    engine = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
    engine.start();
    client = client(URI.create(engine.baseUrl()), Duration.ofMillis(300));
  }

  @AfterEach
  void stop() {
    engine.stop();
  }

  private static EngineClient client(URI baseUrl, Duration readTimeout) {
    return new EngineClient(RestClient.builder(), baseUrl, Duration.ofMillis(500), readTimeout);
  }

  @Test
  void createdGameReturnsItsId() {
    engine.stubFor(
        post("/api/v1/games")
            .willReturn(
                aResponse()
                    .withStatus(201)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        """
                        {"id":"%s","board":["EMPTY","EMPTY","EMPTY","EMPTY","EMPTY","EMPTY",
                        "EMPTY","EMPTY","EMPTY"],"status":"IN_PROGRESS","winner":null,
                        "winningLine":null,"moves":[]}\
                        """
                            .formatted(GAME))));

    assertThat(client.createGame()).isEqualTo(new EngineOutcome.Created(GAME));
  }

  @Test
  void createGameFailureIsUnavailable() {
    engine.stubFor(post("/api/v1/games").willReturn(aResponse().withStatus(500)));

    assertThat(client.createGame()).isInstanceOf(EngineOutcome.Unavailable.class);
  }

  @Test
  void noEngineListeningIsUnavailable() throws Exception {
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      closedPort = socket.getLocalPort();
    }
    EngineClient down =
        client(URI.create("http://localhost:" + closedPort), Duration.ofMillis(300));

    assertThat(down.createGame()).isInstanceOf(EngineOutcome.Unavailable.class);
    assertThat(down.submitMove(GAME, 1, Player.X, new Cell(0, 0)))
        .isInstanceOf(EngineOutcome.Unavailable.class);
  }

  @Test
  void confirmedMoveIsMappedToTheSessionsOwnTypes() {
    engine.stubFor(
        post(MOVES)
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        """
                        {"gameId":"%s","seq":5,"player":"X","cell":{"row":0,"col":2},
                         "board":["X","X","X","EMPTY","O","EMPTY","EMPTY","O","EMPTY"],
                         "status":"WON","winner":"X",
                         "winningLine":[{"row":0,"col":0},{"row":0,"col":1},{"row":0,"col":2}],
                         "appliedAt":"2026-01-01T00:00:05Z"}\
                        """
                            .formatted(GAME))));

    EngineOutcome outcome = client.submitMove(GAME, 5, Player.X, new Cell(0, 2));

    assertThat(outcome).isInstanceOf(EngineOutcome.Confirmed.class);
    Confirmation c = ((EngineOutcome.Confirmed) outcome).confirmation();
    assertThat(c.seq()).isEqualTo(5);
    assertThat(c.player()).isEqualTo(Player.X);
    assertThat(c.cell()).isEqualTo(new Cell(0, 2));
    assertThat(c.board().marks()).startsWith(Mark.X, Mark.X, Mark.X, Mark.EMPTY, Mark.O);
    assertThat(c.status()).isEqualTo(GameStatus.WON);
    assertThat(c.winner()).isEqualTo(Player.X);
    assertThat(c.winningLine()).containsExactly(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2));
    engine.verify(
        postRequestedFor(urlEqualTo(MOVES))
            .withRequestBody(
                equalToJson("{\"seq\":5,\"player\":\"X\",\"cell\":{\"row\":0,\"col\":2}}")));
  }

  @Test
  void aSequenceConflictIsARefusalNamingTheRule() {
    stubProblem(
        409,
        "urn:tictactoe:problem:sequence-conflict",
        "Each move number is accepted once and in order.");

    assertThat(client.submitMove(GAME, 3, Player.X, new Cell(0, 0)))
        .isEqualTo(
            new EngineOutcome.Refused(
                "urn:tictactoe:problem:sequence-conflict",
                "Each move number is accepted once and in order."));
  }

  @Test
  void aGameRuleIsARefusalNamingTheRule() {
    stubProblem(422, "urn:tictactoe:problem:cell-occupied", "That cell is already taken.");

    assertThat(client.submitMove(GAME, 2, Player.O, new Cell(0, 0)))
        .isEqualTo(
            new EngineOutcome.Refused(
                "urn:tictactoe:problem:cell-occupied", "That cell is already taken."));
  }

  @Test
  void aMalformedMoveRequestIsRejectedNotRefusedAndNotRetryable() {
    stubProblem(
        400,
        "urn:tictactoe:problem:invalid-request",
        "The move must have a player and a cell. A move number is optional, from 1.");

    EngineOutcome outcome = client.submitMove(GAME, 1, Player.X, new Cell(0, 0));

    assertThat(outcome).isEqualTo(new EngineOutcome.Rejected(400));
    assertThat(outcome.retryable()).isFalse();
  }

  @Test
  void anyClientErrorToCreateAGameIsRejectedEvenWithAnUnreadableBody() {
    engine.stubFor(
        post("/api/v1/games")
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withHeader("Content-Type", "text/html")
                    .withBody("<html>Not Found</html>")));
    assertThat(client.createGame()).isEqualTo(new EngineOutcome.Rejected(404));

    engine.stubFor(
        post("/api/v1/games")
            .willReturn(
                aResponse()
                    .withStatus(400)
                    .withHeader("Content-Type", PROBLEM)
                    .withBody(
                        "{\"type\":\"urn:tictactoe:problem:invalid-request\",\"status\":400}")));
    assertThat(client.createGame()).isEqualTo(new EngineOutcome.Rejected(400));
  }

  @Test
  void anUnreadableRefusalBodyStillRefusesTheMoveWithAGenericMessage() {
    engine.stubFor(
        post(MOVES)
            .willReturn(
                aResponse()
                    .withStatus(422)
                    .withHeader("Content-Type", "text/html")
                    .withBody("<html>nope</html>")));

    assertThat(client.submitMove(GAME, 1, Player.X, new Cell(0, 0)))
        .isEqualTo(new EngineOutcome.Refused("about:blank", "The game engine refused the move."));
  }

  @Test
  void anUnknownGameIsALostGame() {
    stubProblem(404, "urn:tictactoe:problem:game-not-found", "No game with this id exists.");

    assertThat(client.submitMove(GAME, 1, Player.X, new Cell(0, 0)))
        .isInstanceOf(EngineOutcome.GameLost.class);
  }

  @Test
  void anInternalEngineFailureIsUnavailable() {
    engine.stubFor(post(MOVES).willReturn(aResponse().withStatus(500)));

    assertThat(client.submitMove(GAME, 1, Player.X, new Cell(0, 0)))
        .isInstanceOf(EngineOutcome.Unavailable.class);
  }

  @Test
  void aResetConnectionIsUnavailable() {
    engine.stubFor(post(MOVES).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

    assertThat(client.submitMove(GAME, 1, Player.X, new Cell(0, 0)))
        .isInstanceOf(EngineOutcome.Unavailable.class);
  }

  @Test
  void noAnswerWithinTheReadTimeoutIsUnavailable() {
    engine.stubFor(post(MOVES).willReturn(aResponse().withStatus(200).withFixedDelay(1500)));

    long started = System.nanoTime();
    EngineOutcome outcome = client.submitMove(GAME, 1, Player.X, new Cell(0, 0));

    assertThat(outcome).isInstanceOf(EngineOutcome.Unavailable.class);
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1200));
  }

  @Test
  void anUnreadableSuccessBodyIsUnavailable() {
    engine.stubFor(
        post(MOVES)
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"seq\":1}")));
    assertThat(client.submitMove(GAME, 1, Player.X, new Cell(0, 0)))
        .isInstanceOf(EngineOutcome.Unavailable.class);

    engine.stubFor(
        post(MOVES)
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("not json")));
    assertThat(client.submitMove(GAME, 1, Player.X, new Cell(0, 0)))
        .isInstanceOf(EngineOutcome.Unavailable.class);
  }

  @Test
  void exactlyOneHttpAttemptPerCall() {
    engine.stubFor(post(MOVES).willReturn(aResponse().withStatus(500)));

    client.submitMove(GAME, 1, Player.X, new Cell(0, 0));

    engine.verify(1, postRequestedFor(urlEqualTo(MOVES)));
  }

  @Test
  void theCallersGameIdStaysInTheLoggingContextAfterAMoveCall() {
    engine.stubFor(post(MOVES).willReturn(aResponse().withStatus(500)));
    MDC.put("gameId", GAME.toString()); // the simulation sets it for its whole loop
    try {
      client.submitMove(GAME, 1, Player.X, new Cell(0, 0));

      assertThat(MDC.get("gameId")).isEqualTo(GAME.toString());
    } finally {
      MDC.remove("gameId");
    }
  }

  private void stubProblem(int status, String type, String detail) {
    engine.stubFor(
        post(MOVES)
            .willReturn(
                aResponse()
                    .withStatus(status)
                    .withHeader("Content-Type", PROBLEM)
                    .withBody(
                        "{\"type\":\"%s\",\"title\":\"t\",\"status\":%d,\"detail\":\"%s\",\"code\":\"game.x\"}"
                            .formatted(type, status, detail))));
  }
}
