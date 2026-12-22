package com.tictactoe.session.adapters.out.engine;

import com.tictactoe.session.adapters.out.engine.EngineDtos.CellDto;
import com.tictactoe.session.adapters.out.engine.EngineDtos.GameDto;
import com.tictactoe.session.adapters.out.engine.EngineDtos.MoveConfirmationDto;
import com.tictactoe.session.adapters.out.engine.EngineDtos.MoveSubmissionDto;
import com.tictactoe.session.adapters.out.engine.EngineDtos.ProblemDto;
import com.tictactoe.session.app.EngineOutcome;
import com.tictactoe.session.app.EnginePort;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Player;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;

/**
 * Calls the engine over {@link RestClient} with explicit connect/read timeouts and classifies every
 * answer (ADR-0005). One HTTP attempt per call.
 */
public class EngineClient implements EnginePort {

  private static final Logger log = LoggerFactory.getLogger(EngineClient.class);

  private final RestClient http;

  public EngineClient(
      RestClient.Builder builder, URI baseUrl, Duration connectTimeout, Duration readTimeout) {
    // HTTP/1.1: no h2c upgrade round-trip on every POST.
    HttpClient jdk =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(connectTimeout)
            .build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
    factory.setReadTimeout(readTimeout);
    this.http = builder.clone().baseUrl(baseUrl.toString()).requestFactory(factory).build();
  }

  @Override
  public EngineOutcome createGame() {
    return call(() ->
        http.post()
            .uri("/api/v1/games")
            .accept(MediaType.APPLICATION_JSON)
            .exchange((request, response) -> {
              HttpStatusCode status = response.getStatusCode();
              if (status.is2xxSuccessful()) {
                GameDto game = response.bodyTo(GameDto.class);
                return new EngineOutcome.Created(
                    Objects.requireNonNull(Objects.requireNonNull(game).id()));
              }
              return failure(status, readProblem(response), false);
            }));
  }

  @Override
  public EngineOutcome submitMove(UUID gameId, int seq, Player player, Cell cell) {
    String callersGameId = MDC.get("gameId"); // the simulation keeps it for its whole loop
    MDC.put("gameId", gameId.toString());
    try {
      MoveSubmissionDto body =
          new MoveSubmissionDto(seq, player, new CellDto(cell.row(), cell.col()));
      return call(() ->
          http.post()
              .uri("/api/v1/games/{gameId}/moves", gameId)
              .contentType(MediaType.APPLICATION_JSON)
              .accept(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON)
              .body(body)
              .exchange((request, response) -> {
                HttpStatusCode status = response.getStatusCode();
                if (status.is2xxSuccessful()) {
                  MoveConfirmationDto dto = response.bodyTo(MoveConfirmationDto.class);
                  return new EngineOutcome.Confirmed(Objects.requireNonNull(dto).toConfirmation());
                }
                return failure(status, readProblem(response), true);
              }));
    } finally {
      if (callersGameId == null) {
        MDC.remove("gameId");
      } else {
        MDC.put("gameId", callersGameId);
      }
    }
  }

  private static ProblemDto readProblem(ConvertibleClientHttpResponse response) {
    try {
      return response.bodyTo(ProblemDto.class);
    } catch (RuntimeException e) {
      return null;
    }
  }

  /**
   * Classifies a non-2xx answer. On a move: 404 is a lost game, 409 / 422 a refusal under a game
   * rule. Any other 4xx (a malformed move, or any 4xx to create a game) means the engine rejected
   * the request itself, which a retry cannot fix. 5xx and anything else is unavailability.
   */
  private static EngineOutcome failure(HttpStatusCode status, ProblemDto problem, boolean move) {
    int code = status.value();
    if (move && code == 404) {
      return new EngineOutcome.GameLost();
    }
    if (move && (code == 409 || code == 422)) {
      String type = problem == null || problem.type() == null ? "about:blank" : problem.type();
      String detail =
          problem == null || problem.detail() == null
              ? "The game engine refused the move."
              : problem.detail();
      return new EngineOutcome.Refused(type, detail);
    }
    if (status.is4xxClientError()) {
      log.error(
          "Engine rejected the session's {} request with {}: {}",
          move ? "move" : "create-game",
          code,
          problem == null ? "no readable problem" : problem.detail());
      return new EngineOutcome.Rejected(code);
    }
    return new EngineOutcome.Unavailable("engine answered " + code);
  }

  private static EngineOutcome call(Supplier<EngineOutcome> exchange) {
    try {
      return exchange.get();
    } catch (RestClientException | NullPointerException | IllegalArgumentException e) {
      log.warn("Engine call failed: {}", e.toString());
      return new EngineOutcome.Unavailable(e.getClass().getSimpleName());
    }
  }
}
