package com.tictactoe.session.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tictactoe.session.domain.LanguageModelNotAllowedException;
import com.tictactoe.session.domain.LanguageModelNotOfferedException;
import com.tictactoe.session.domain.ModelSessionLimitReachedException;
import com.tictactoe.session.domain.ModelUnavailableException;
import com.tictactoe.session.domain.SessionAlreadyStartedException;
import com.tictactoe.session.domain.SessionLimitReachedException;
import com.tictactoe.session.domain.SessionNotFoundException;
import com.tictactoe.session.domain.UnknownStrategyException;
import java.util.List;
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
 * Maps every session error to RFC 9457 Problem Details with a stable {@code type} and {@code code}.
 */
@RestControllerAdvice
class ProblemDetailsAdvice {

  private static final Logger log = LoggerFactory.getLogger(ProblemDetailsAdvice.class);
  private static final String URN = "urn:tictactoe:problem:";

  /** RFC 9457 body plus {@code code} (and the offered strategies on an unknown strategy). */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Problem(
      String type,
      String title,
      int status,
      String detail,
      String code,
      List<String> availableStrategies,
      List<String> availableLanguageModels) {

    Problem(String type, String title, int status, String detail, String code) {
      this(type, title, status, detail, code, null, null);
    }
  }

  /** The single answer for every unknown, made-up, mistyped or expired id (AC-16). */
  static final Problem SESSION_NOT_FOUND =
      new Problem(
          URN + "session-not-found",
          "Session not found",
          404,
          "This session does not exist or is no longer available.",
          "session.not_found");

  @ExceptionHandler({SessionNotFoundException.class, MethodArgumentTypeMismatchException.class})
  ResponseEntity<Problem> notFound() {
    return respond(HttpStatus.NOT_FOUND, SESSION_NOT_FOUND);
  }

  @ExceptionHandler(UnknownStrategyException.class)
  ResponseEntity<Problem> unknownStrategy(UnknownStrategyException e) {
    return respond(
        HttpStatus.UNPROCESSABLE_CONTENT,
        new Problem(
            URN + "unknown-strategy",
            "Unknown strategy",
            422,
            e.getMessage(),
            "session.unknown_strategy",
            e.availableStrategies(),
            null));
  }

  @ExceptionHandler(ModelUnavailableException.class)
  ResponseEntity<Problem> modelUnavailable(ModelUnavailableException e) {
    return unprocessable("model-unavailable", "Model strategy unavailable", e, "model_unavailable");
  }

  @ExceptionHandler(LanguageModelNotOfferedException.class)
  ResponseEntity<Problem> languageModelNotOffered(LanguageModelNotOfferedException e) {
    return respond(
        HttpStatus.UNPROCESSABLE_CONTENT,
        new Problem(
            URN + "language-model-not-offered",
            "Language model not offered",
            422,
            e.getMessage(),
            "session.language_model_not_offered",
            null,
            e.availableLanguageModels()));
  }

  @ExceptionHandler(LanguageModelNotAllowedException.class)
  ResponseEntity<Problem> languageModelNotAllowed(LanguageModelNotAllowedException e) {
    return unprocessable(
        "language-model-not-allowed",
        "Language model not allowed",
        e,
        "language_model_not_allowed");
  }

  @ExceptionHandler(ModelSessionLimitReachedException.class)
  ResponseEntity<Problem> modelLimitReached(ModelSessionLimitReachedException e) {
    return unprocessable(
        "model-session-limit-reached",
        "Too many games with a language model",
        e,
        "model_limit_reached");
  }

  private static ResponseEntity<Problem> unprocessable(
      String type, String title, RuntimeException e, String code) {
    return respond(
        HttpStatus.UNPROCESSABLE_CONTENT,
        new Problem(URN + type, title, 422, e.getMessage(), "session." + code));
  }

  @ExceptionHandler(SessionLimitReachedException.class)
  ResponseEntity<Problem> limitReached(SessionLimitReachedException e) {
    return respond(
        HttpStatus.UNPROCESSABLE_CONTENT,
        new Problem(
            URN + "session-limit-reached",
            "Too many games running",
            422,
            e.getMessage(),
            "session.limit_reached"));
  }

  @ExceptionHandler(SessionAlreadyStartedException.class)
  ResponseEntity<Problem> alreadyStarted(SessionAlreadyStartedException e) {
    return respond(
        HttpStatus.CONFLICT,
        new Problem(
            URN + "session-already-started",
            "Session already started",
            409,
            e.getMessage(),
            "session.already_started"));
  }

  @ExceptionHandler({InvalidSessionRequestException.class, HttpMessageNotReadableException.class})
  ResponseEntity<Problem> invalidRequest() {
    return respond(
        HttpStatus.BAD_REQUEST,
        new Problem(
            URN + "invalid-request",
            "Invalid request",
            400,
            "Both strategyX and strategyO are required.",
            "session.invalid_request"));
  }

  /** Framework errors (405, 415, unknown path …) keep their status; anything else is a 500. */
  @ExceptionHandler(Exception.class)
  ResponseEntity<Problem> other(Exception e) {
    if (e instanceof ErrorResponse framework && framework.getStatusCode().value() < 500) {
      HttpStatusCode status = framework.getStatusCode();
      HttpStatus known = HttpStatus.resolve(status.value());
      String title = known == null ? "Error" : known.getReasonPhrase();
      return respond(
          status,
          new Problem("about:blank", title, status.value(), null, "session.invalid_request"));
    }
    log.error("Unexpected session-service failure", e);
    return respond(
        HttpStatus.INTERNAL_SERVER_ERROR,
        new Problem("about:blank", "Internal Server Error", 500, null, "session.internal_error"));
  }

  static ResponseEntity<Problem> respond(HttpStatusCode status, Problem body) {
    return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body);
  }
}
