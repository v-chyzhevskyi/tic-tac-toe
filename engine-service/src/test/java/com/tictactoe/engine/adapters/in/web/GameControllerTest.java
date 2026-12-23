package com.tictactoe.engine.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GameControllerTest {

  @Value("${local.server.port}")
  int port;

  private final HttpClient http = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void createGameReturns201WithLocationAndAnEmptyGame() throws Exception {
    HttpResponse<String> response = post("/api/v1/games", null);

    assertThat(response.statusCode()).isEqualTo(201);
    JsonNode game = json.readTree(response.body());
    String id = game.get("id").asString();
    assertThat(UUID.fromString(id)).isNotNull();
    assertThat(response.headers().firstValue("Location")).hasValue("/api/v1/games/" + id);
    assertThat(game.get("board")).hasSize(9);
    assertThat(game.get("board").get(0).asString()).isEqualTo("EMPTY");
    assertThat(game.get("status").asString()).isEqualTo("IN_PROGRESS");
    assertThat(game.has("winner")).isTrue();
    assertThat(game.get("winner").isNull()).isTrue();
    assertThat(game.get("winningLine").isNull()).isTrue();
    assertThat(game.get("moves")).isEmpty();
  }

  @Test
  void submitMoveAppliesItAndReturnsTheConfirmation() throws Exception {
    String id = newGame();

    HttpResponse<String> response = move(id, 1, "X", 1, 1);

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode c = json.readTree(response.body());
    assertThat(c.get("gameId").asString()).isEqualTo(id);
    assertThat(c.get("seq").asInt()).isEqualTo(1);
    assertThat(c.get("player").asString()).isEqualTo("X");
    assertThat(c.get("cell").get("row").asInt()).isEqualTo(1);
    assertThat(c.get("cell").get("col").asInt()).isEqualTo(1);
    assertThat(c.get("board").get(4).asString()).isEqualTo("X");
    assertThat(c.get("status").asString()).isEqualTo("IN_PROGRESS");
    assertThat(c.get("winner").isNull()).isTrue();
    assertThat(c.get("appliedAt").asString()).matches("\\d{4}-\\d\\d-\\d\\dT.*Z");
  }

  @Test
  void identicalRetryOfTheWinningMoveReturnsABodyEqualToTheFirst() throws Exception {
    String id = newGame();
    move(id, 1, "X", 0, 0);
    move(id, 2, "O", 1, 1);
    move(id, 3, "X", 0, 1);
    move(id, 4, "O", 2, 1);
    HttpResponse<String> first = move(id, 5, "X", 0, 2);

    HttpResponse<String> retry = move(id, 5, "X", 0, 2);

    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(retry.statusCode()).isEqualTo(200);
    assertThat(json.readTree(retry.body())).isEqualTo(json.readTree(first.body()));
    JsonNode c = json.readTree(first.body());
    assertThat(c.get("status").asString()).isEqualTo("WON");
    assertThat(c.get("winner").asString()).isEqualTo("X");
    assertThat(c.get("winningLine")).hasSize(3);
  }

  @Test
  void getGameShowsTheAppliedMovesBoardAndStatus() throws Exception {
    String id = newGame();
    move(id, 1, "X", 0, 0);
    move(id, 2, "O", 1, 1);

    HttpResponse<String> response = get("/api/v1/games/" + id);

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode game = json.readTree(response.body());
    assertThat(game.get("id").asString()).isEqualTo(id);
    assertThat(game.get("board").get(0).asString()).isEqualTo("X");
    assertThat(game.get("board").get(4).asString()).isEqualTo("O");
    assertThat(game.get("status").asString()).isEqualTo("IN_PROGRESS");
    assertThat(game.get("moves")).hasSize(2);
    assertThat(game.get("moves").get(1).get("seq").asInt()).isEqualTo(2);
    assertThat(game.get("moves").get(1).get("player").asString()).isEqualTo("O");
    assertThat(game.get("moves").get(1).get("cell").get("row").asInt()).isEqualTo(1);
    assertThat(game.get("moves").get(1).has("confirmation")).isFalse();
  }

  @Test
  void unknownGameIs404OnGetAndSubmit() throws Exception {
    String unknown = UUID.randomUUID().toString();

    assertProblem(get("/api/v1/games/" + unknown), 404, "game-not-found", "game.not_found");
    assertProblem(move(unknown, 1, "X", 0, 0), 404, "game-not-found", "game.not_found");
  }

  @Test
  void aGameIdThatIsNotAUuidIs404() throws Exception {
    assertProblem(get("/api/v1/games/not-a-uuid"), 404, "game-not-found", "game.not_found");
  }

  @Test
  void differentCellUnderAnAppliedNumberIs409() throws Exception {
    String id = newGame();
    move(id, 1, "X", 0, 0);

    assertProblem(move(id, 1, "X", 2, 2), 409, "sequence-conflict", "game.sequence_conflict");
  }

  @Test
  void aGapInMoveNumbersIs409() throws Exception {
    String id = newGame();

    assertProblem(move(id, 3, "X", 2, 2), 409, "sequence-conflict", "game.sequence_conflict");
  }

  @Test
  void eachBrokenGameRuleIs422WithItsOwnTypeAndDetail() throws Exception {
    String id = newGame();
    move(id, 1, "X", 0, 0);

    HttpResponse<String> occupied = move(id, 2, "O", 0, 0);
    assertProblem(occupied, 422, "cell-occupied", "game.cell_occupied");
    assertThat(json.readTree(occupied.body()).get("detail").asString())
        .isEqualTo("That cell is already taken.");
    assertProblem(move(id, 2, "O", 5, 0), 422, "cell-off-board", "game.cell_off_board");
    assertProblem(move(id, 2, "X", 1, 1), 422, "out-of-turn", "game.out_of_turn");
    assertThat(json.readTree(get("/api/v1/games/" + id).body()).get("moves")).hasSize(1);
  }

  @Test
  void aMoveAfterTheGameIsOverIs422() throws Exception {
    String id = newGame();
    move(id, 1, "X", 0, 0);
    move(id, 2, "O", 1, 1);
    move(id, 3, "X", 0, 1);
    move(id, 4, "O", 2, 1);
    move(id, 5, "X", 0, 2);

    assertProblem(move(id, 6, "O", 2, 2), 422, "game-already-over", "game.already_over");
  }

  @Test
  void theAssignmentsPathsPlayAWholeGameWithoutMoveNumbers() throws Exception {
    String id = json.readTree(post("/games", null).body()).get("id").asString();
    String path = "/games/" + id + "/move";

    assertThat(json.readTree(post(path, unnumbered("X", 0, 0)).body()).get("seq").asInt())
        .isEqualTo(1);
    post(path, unnumbered("O", 1, 1));
    post(path, unnumbered("X", 0, 1));
    post(path, unnumbered("O", 2, 1));
    HttpResponse<String> winning = post(path, unnumbered("X", 0, 2));

    assertThat(winning.statusCode()).isEqualTo(200);
    assertThat(json.readTree(winning.body()).get("status").asString()).isEqualTo("WON");
    HttpResponse<String> game = get("/games/" + id);
    assertThat(game.statusCode()).isEqualTo(200);
    assertThat(game.body()).isEqualTo(get("/api/v1/games/" + id).body());
    assertThat(json.readTree(game.body()).get("moves")).hasSize(5);
    assertProblem(post(path, unnumbered("O", 2, 2)), 422, "game-already-over", "game.already_over");
  }

  @Test
  void aMoveWithoutANumberStillObeysTheRules() throws Exception {
    String id = newGame();
    String path = "/games/" + id + "/move";
    post(path, unnumbered("X", 0, 0));

    assertProblem(post(path, unnumbered("X", 1, 1)), 422, "out-of-turn", "game.out_of_turn");
    assertProblem(post(path, unnumbered("O", 0, 0)), 422, "cell-occupied", "game.cell_occupied");
    assertProblem(
        post("/games/" + UUID.randomUUID() + "/move", unnumbered("X", 0, 0)),
        404,
        "game-not-found",
        "game.not_found");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"seq\":0,\"player\":\"X\",\"cell\":{\"row\":0,\"col\":0}}",
        "{\"seq\":1,\"player\":\"X\"}",
        "{\"seq\":1,\"cell\":{\"row\":0,\"col\":0}}",
        "{\"seq\":1,\"player\":\"Z\",\"cell\":{\"row\":0,\"col\":0}}",
        "{\"seq\":\"one\",\"player\":\"X\",\"cell\":{\"row\":0,\"col\":0}}",
        "{\"seq\":1,\"player\":\"X\",\"cell\":{\"row\":0}}",
        "{\"seq\":1,\"player\":\"X\",\"cell\":{\"row\":0,\"col\":0},\"extra\":true}",
        "not json"
      })
  void malformedSubmissionsAre400(String body) throws Exception {
    String id = newGame();

    HttpResponse<String> response = post("/api/v1/games/" + id + "/moves", body);

    assertProblem(response, 400, "invalid-request", "game.invalid_request");
    assertThat(json.readTree(response.body()).get("detail").asString())
        .isEqualTo("The move must have a player and a cell. A move number is optional, from 1.");
  }

  private void assertProblem(HttpResponse<String> response, int status, String type, String code)
      throws Exception {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(ct -> assertThat(ct).startsWith("application/problem+json"));
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("type").asString()).isEqualTo("urn:tictactoe:problem:" + type);
    assertThat(problem.get("status").asInt()).isEqualTo(status);
    assertThat(problem.get("code").asString()).isEqualTo(code);
    assertThat(problem.get("title").asString()).isNotBlank();
    assertThat(problem.get("detail").asString()).isNotBlank();
    assertThat(problem.has("instance")).isFalse();
  }

  private String newGame() throws Exception {
    return json.readTree(post("/api/v1/games", null).body()).get("id").asString();
  }

  private static String unnumbered(String player, int row, int col) {
    return "{\"player\":\"%s\",\"cell\":{\"row\":%d,\"col\":%d}}".formatted(player, row, col);
  }

  private HttpResponse<String> move(String gameId, int seq, String player, int row, int col)
      throws Exception {
    return post(
        "/api/v1/games/" + gameId + "/moves",
        "{\"seq\":%d,\"player\":\"%s\",\"cell\":{\"row\":%d,\"col\":%d}}"
            .formatted(seq, player, row, col));
  }

  private HttpResponse<String> get(String path) throws Exception {
    return http.send(
        HttpRequest.newBuilder(uri(path)).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String path, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (body == null) {
      request.POST(HttpRequest.BodyPublishers.noBody());
    } else {
      request.header("Content-Type", "application/json");
      request.POST(HttpRequest.BodyPublishers.ofString(body));
    }
    return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
