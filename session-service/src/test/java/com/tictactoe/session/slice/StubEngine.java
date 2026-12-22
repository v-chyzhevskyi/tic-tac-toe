package com.tictactoe.session.slice;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A WireMock extension that plays an honest engine over HTTP (rules duplicated on purpose — the
 * services share no code), with switches to inject outages, refusals, lost confirmations and lost
 * games. Its wire shapes follow the published engine contract (openapi.yaml).
 */
final class StubEngine implements ResponseDefinitionTransformerV2 {

  static final String NAME = "stub-engine";
  private static final Pattern MOVES = Pattern.compile("/api/v1/games/([^/]+)/moves");
  private static final int[][] LINES = {
    {0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}
  };
  private static final JsonMapper JSON = JsonMapper.builder().build();

  record Call(String gameId, int seq, int row, int col, Instant at, boolean failed) {}

  private static final class Game {
    final String[] board = new String[9];
    final List<String> confirmations = new ArrayList<>();
    final List<int[]> cells = new ArrayList<>();
    String status = "IN_PROGRESS";

    Game() {
      Arrays.fill(board, "EMPTY");
    }
  }

  final Map<String, Game> games = new ConcurrentHashMap<>();
  final List<Call> calls = new CopyOnWriteArrayList<>();
  final List<Instant> creates = new CopyOnWriteArrayList<>();

  // --- switches, reset before each test ---
  volatile boolean downFromStart;
  volatile int outageAtSeq;
  volatile Duration outageLength = Duration.ZERO;
  volatile Instant outageUntil = Instant.MIN;
  volatile boolean outageHangs;
  volatile int refuseAtSeq;
  volatile int refuseStatus;
  volatile int loseConfirmationOfSeq;
  volatile int lostGameAtSeq;

  void reset() {
    games.clear();
    calls.clear();
    creates.clear();
    downFromStart = false;
    outageAtSeq = 0;
    outageLength = Duration.ZERO;
    outageUntil = Instant.MIN;
    outageHangs = false;
    refuseAtSeq = 0;
    loseConfirmationOfSeq = 0;
    lostGameAtSeq = 0;
  }

  @Override
  public String getName() {
    return NAME;
  }

  @Override
  public boolean applyGlobally() {
    return false;
  }

  @Override
  public ResponseDefinition transform(ServeEvent event) {
    String path = event.getRequest().getUrl();
    if (path.equals("/api/v1/games")) {
      creates.add(Instant.now());
      if (downFromStart) {
        return unavailable(creates.size());
      }
      String id = UUID.randomUUID().toString();
      games.put(id, new Game());
      return json(201, gameJson(id, games.get(id)));
    }
    Matcher m = MOVES.matcher(path);
    if (!m.matches()) {
      return json(404, "{}");
    }
    String gameId = m.group(1);
    JsonNode body = JSON.readTree(event.getRequest().getBodyAsString());
    int seq = body.get("seq").asInt();
    int row = body.get("cell").get("row").asInt();
    int col = body.get("cell").get("col").asInt();
    Instant now = Instant.now();
    if (seq == outageAtSeq && outageUntil == Instant.MIN) {
      outageUntil = now.plus(outageLength);
    }
    if (now.isBefore(outageUntil)) {
      calls.add(new Call(gameId, seq, row, col, now, true));
      return outageHangs ? hanging() : unavailable(calls.size());
    }
    calls.add(new Call(gameId, seq, row, col, now, false));
    if (seq == lostGameAtSeq) {
      return problem(404, "game-not-found", "No game with this id exists.", "game.not_found");
    }
    if (seq == refuseAtSeq) {
      return refuseStatus == 409
          ? problem(
              409,
              "sequence-conflict",
              "Each move number is accepted once and in order.",
              "game.sequence_conflict")
          : problem(422, "cell-occupied", "That cell is already taken.", "game.cell_occupied");
    }
    Game game = games.get(gameId);
    if (game == null) {
      return problem(404, "game-not-found", "No game with this id exists.", "game.not_found");
    }
    String confirmation = apply(gameId, game, seq, body.get("player").asString(), row, col);
    if (seq == loseConfirmationOfSeq) {
      loseConfirmationOfSeq = 0; // applied, but the answer comes after the client's read timeout
      return ResponseDefinitionBuilder.responseDefinition()
          .withStatus(200)
          .withHeader("Content-Type", "application/json")
          .withBody(confirmation)
          .withFixedDelay(1500)
          .build();
    }
    return json(200, confirmation);
  }

  private static synchronized String apply(
      String gameId, Game game, int seq, String player, int row, int col) {
    if (seq <= game.confirmations.size()) {
      return game.confirmations.get(seq - 1); // identical retry: the original confirmation
    }
    game.board[row * 3 + col] = player;
    game.cells.add(new int[] {row, col});
    String winner = "null";
    String line = "null";
    for (int[] l : LINES) {
      if (!game.board[l[0]].equals("EMPTY")
          && game.board[l[0]].equals(game.board[l[1]])
          && game.board[l[0]].equals(game.board[l[2]])) {
        game.status = "WON";
        winner = "\"" + player + "\"";
        line = "[" + cell(l[0]) + "," + cell(l[1]) + "," + cell(l[2]) + "]";
      }
    }
    if (game.status.equals("IN_PROGRESS") && !Arrays.asList(game.board).contains("EMPTY")) {
      game.status = "DRAW";
    }
    String c =
        ("{\"gameId\":\"%s\",\"seq\":%d,\"player\":\"%s\",\"cell\":{\"row\":%d,\"col\":%d},\"board\":%s,"
                + "\"status\":\"%s\",\"winner\":%s,\"winningLine\":%s,\"appliedAt\":\"%s\"}")
            .formatted(
                gameId,
                seq,
                player,
                row,
                col,
                boardJson(game),
                game.status,
                winner,
                line,
                Instant.now());
    game.confirmations.add(c);
    return c;
  }

  private static String cell(int index) {
    return "{\"row\":%d,\"col\":%d}".formatted(index / 3, index % 3);
  }

  private static String boardJson(Game game) {
    return Arrays.stream(game.board).map(m -> "\"" + m + "\"").toList().toString().replace(" ", "");
  }

  private static String gameJson(String id, Game game) {
    return "{\"id\":\"%s\",\"board\":%s,\"status\":\"%s\",\"winner\":null,\"winningLine\":null,\"moves\":[]}"
        .formatted(id, boardJson(game), game.status);
  }

  /** Alternates a reset connection and a 503, the two shapes of "engine down". */
  private static ResponseDefinition unavailable(int n) {
    return n % 2 == 0
        ? ResponseDefinitionBuilder.responseDefinition()
            .withFault(Fault.CONNECTION_RESET_BY_PEER)
            .build()
        : json(503, "");
  }

  /** An engine that stops answering: the reply comes after the client's 1 s read timeout. */
  private static ResponseDefinition hanging() {
    return ResponseDefinitionBuilder.responseDefinition()
        .withStatus(503)
        .withFixedDelay(1500)
        .build();
  }

  private static ResponseDefinition problem(int status, String slug, String detail, String code) {
    return ResponseDefinitionBuilder.responseDefinition()
        .withStatus(status)
        .withHeader("Content-Type", "application/problem+json")
        .withBody(
            "{\"type\":\"urn:tictactoe:problem:%s\",\"title\":\"t\",\"status\":%d,\"detail\":\"%s\",\"code\":\"%s\"}"
                .formatted(slug, status, detail, code))
        .build();
  }

  private static ResponseDefinition json(int status, String body) {
    return ResponseDefinitionBuilder.responseDefinition()
        .withStatus(status)
        .withHeader("Content-Type", "application/json")
        .withBody(body)
        .build();
  }

  /** The engine's board for a game, row-major. */
  List<String> board(String gameId) {
    return List.of(games.get(gameId).board);
  }

  List<Call> callsFor(String gameId, int seq) {
    return calls.stream().filter(c -> c.gameId().equals(gameId) && c.seq() == seq).toList();
  }
}
