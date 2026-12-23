package com.tictactoe.engine.adapters.in.web;

import com.tictactoe.engine.adapters.in.web.GameDtos.GameDto;
import com.tictactoe.engine.adapters.in.web.GameDtos.MoveConfirmationDto;
import com.tictactoe.engine.adapters.in.web.GameDtos.MoveSubmission;
import com.tictactoe.engine.app.CreateGame;
import com.tictactoe.engine.app.GetGame;
import com.tictactoe.engine.app.SubmitMove;
import com.tictactoe.engine.domain.Game;
import java.net.URI;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The engine's HTTP face: create a game, submit a move, read a game. Every path also answers
 * without {@code /api/v1}, and {@code /move} is {@code /moves}: the assignment's own endpoints.
 */
@RestController
@RequestMapping({"/api/v1/games", "/games"})
class GameController {

  private final CreateGame createGame;
  private final SubmitMove submitMove;
  private final GetGame getGame;

  GameController(CreateGame createGame, SubmitMove submitMove, GetGame getGame) {
    this.createGame = createGame;
    this.submitMove = submitMove;
    this.getGame = getGame;
  }

  @PostMapping
  ResponseEntity<GameDto> create() {
    Game game = createGame.execute();
    return withGameId(
        game.id(),
        () ->
            ResponseEntity.created(URI.create("/api/v1/games/" + game.id()))
                .body(GameDto.of(game)));
  }

  @GetMapping("/{gameId}")
  GameDto get(@PathVariable UUID gameId) {
    return withGameId(gameId, () -> GameDto.of(getGame.execute(gameId)));
  }

  @PostMapping({"/{gameId}/moves", "/{gameId}/move"})
  MoveConfirmationDto submit(@PathVariable UUID gameId, @RequestBody MoveSubmission move) {
    if ((move.seq() != null && move.seq() < 1)
        || move.player() == null
        || move.cell() == null
        || move.cell().row() == null
        || move.cell().col() == null) {
      throw new InvalidMoveRequestException();
    }
    int row = move.cell().row();
    int col = move.cell().col();
    return withGameId(
        gameId,
        () ->
            MoveConfirmationDto.of(
                move.seq() == null
                    ? submitMove.executeNext(gameId, move.player(), row, col)
                    : submitMove.execute(gameId, move.seq(), move.player(), row, col)));
  }

  private static <T> T withGameId(UUID gameId, Supplier<T> action) {
    try (MDC.MDCCloseable ignored = MDC.putCloseable("gameId", gameId.toString())) {
      return action.get();
    }
  }
}
