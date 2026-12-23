package com.tictactoe.engine.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tictactoe.engine.domain.CellOccupiedException;
import com.tictactoe.engine.domain.CellOffBoardException;
import com.tictactoe.engine.domain.GameAlreadyOverException;
import com.tictactoe.engine.domain.GameNotFoundException;
import com.tictactoe.engine.domain.GameRuleViolation;
import com.tictactoe.engine.domain.OutOfTurnException;
import com.tictactoe.engine.domain.SequenceConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps every engine error to RFC 9457 Problem Details with a stable {@code type} and {@code code}.
 */
@RestControllerAdvice
class ProblemDetailsAdvice {

  private static final Logger log = LoggerFactory.getLogger(ProblemDetailsAdvice.class);
  private static final String URN = "urn:tictactoe:problem:";
  private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

  /** RFC 9457 body plus the {@code code} extension. {@code instance} is never sent. */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Problem(String type, String title, int status, String detail, String code) {}

  @ExceptionHandler(GameNotFoundException.class)
  ResponseEntity<Problem> notFound() {
    return gameNotFound();
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ResponseEntity<Problem> badPathVariable() {
    return gameNotFound();
  }

  @ExceptionHandler(GameRuleViolation.class)
  ResponseEntity<Problem> ruleViolation(GameRuleViolation e) {
    return switch (e) {
      case SequenceConflictException x ->
          problem(
              HttpStatus.CONFLICT,
              "sequence-conflict",
              "Move number conflict",
              e,
              "sequence_conflict");
      case GameAlreadyOverException x ->
          problem(
              HttpStatus.UNPROCESSABLE_CONTENT,
              "game-already-over",
              "Game already over",
              e,
              "already_over");
      case OutOfTurnException x ->
          problem(HttpStatus.UNPROCESSABLE_CONTENT, "out-of-turn", "Out of turn", e, "out_of_turn");
      case CellOccupiedException x ->
          problem(
              HttpStatus.UNPROCESSABLE_CONTENT,
              "cell-occupied",
              "Cell occupied",
              e,
              "cell_occupied");
      case CellOffBoardException x ->
          problem(
              HttpStatus.UNPROCESSABLE_CONTENT,
              "cell-off-board",
              "Cell off the board",
              e,
              "cell_off_board");
    };
  }

  @ExceptionHandler({InvalidMoveRequestException.class, HttpMessageNotReadableException.class})
  ResponseEntity<Problem> invalidRequest() {
    return respond(
        HttpStatus.BAD_REQUEST,
        new Problem(
            URN + "invalid-request",
            "Invalid request",
            400,
            "The move must have a player and a cell. A move number is optional, from 1.",
            "game.invalid_request"));
  }

  /** Framework errors (405, 415, unknown path …) keep their status; anything else is a 500. */
  @ExceptionHandler(Exception.class)
  ResponseEntity<Problem> other(Exception e) {
    if (e instanceof ErrorResponse framework && framework.getStatusCode().value() < 500) {
      HttpStatusCode status = framework.getStatusCode();
      HttpStatus known = HttpStatus.resolve(status.value());
      String title = known == null ? "Error" : known.getReasonPhrase();
      return respond(
          status, new Problem("about:blank", title, status.value(), null, "game.invalid_request"));
    }
    log.error("Unexpected engine failure", e);
    return respond(
        HttpStatus.INTERNAL_SERVER_ERROR,
        new Problem("about:blank", "Internal Server Error", 500, null, "game.internal_error"));
  }

  private static ResponseEntity<Problem> gameNotFound() {
    return respond(
        HttpStatus.NOT_FOUND,
        new Problem(
            URN + "game-not-found",
            "Game not found",
            404,
            "No game with this id exists.",
            "game.not_found"));
  }

  private static ResponseEntity<Problem> problem(
      HttpStatus status, String slug, String title, GameRuleViolation e, String code) {
    return respond(
        status, new Problem(URN + slug, title, status.value(), e.getMessage(), "game." + code));
  }

  private static ResponseEntity<Problem> respond(HttpStatusCode status, Problem body) {
    return ResponseEntity.status(status).contentType(PROBLEM_JSON).body(body);
  }
}
