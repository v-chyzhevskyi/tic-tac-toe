package com.tictactoe.session.adapters.in.web;

import com.tictactoe.session.adapters.in.web.dto.CreateSessionRequest;
import com.tictactoe.session.adapters.in.web.dto.SessionDetailsDto;
import com.tictactoe.session.adapters.in.web.dto.StrategyCatalogDto;
import com.tictactoe.session.app.CreateSession;
import com.tictactoe.session.app.GetSession;
import com.tictactoe.session.app.StartSimulation;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.strategy.StrategyCatalog;
import java.net.URI;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The session API: strategies, create, start, details. There is deliberately no operation that
 * places a move (AC-17) and none that lists sessions (AC-16). Every path also answers without
 * {@code /api/v1}, and {@code /simulate} is {@code /start}: the assignment's own endpoints.
 */
@RestController
@RequestMapping({"/api/v1", ""})
class SessionController {

  private static final Logger log = LoggerFactory.getLogger(SessionController.class);

  private final StrategyCatalog catalog;
  private final CreateSession createSession;
  private final StartSimulation startSimulation;
  private final GetSession getSession;

  SessionController(
      StrategyCatalog catalog,
      CreateSession createSession,
      StartSimulation startSimulation,
      GetSession getSession) {
    this.catalog = catalog;
    this.createSession = createSession;
    this.startSimulation = startSimulation;
    this.getSession = getSession;
  }

  @GetMapping("/strategies")
  StrategyCatalogDto strategies() {
    return StrategyCatalogDto.of(catalog);
  }

  @PostMapping("/sessions")
  ResponseEntity<SessionDetailsDto> create(
      @RequestBody(required = false) CreateSessionRequest body) {
    CreateSessionRequest request = body == null ? CreateSessionRequest.EMPTY : body;
    Session session =
        createSession.execute(
            request.strategyX(),
            request.languageModelX(),
            request.strategyO(),
            request.languageModelO());
    return withSessionId(
        session.id(),
        () -> {
          log.info(
              "Session created: X={}{}, O={}{}",
              session.strategyX(),
              session.languageModelX() == null ? "" : " (" + session.languageModelX() + ")",
              session.strategyO(),
              session.languageModelO() == null ? "" : " (" + session.languageModelO() + ")");
          return ResponseEntity.created(URI.create("/api/v1/sessions/" + session.id()))
              .body(SessionDetailsDto.of(session));
        });
  }

  @GetMapping("/sessions/{sessionId}")
  SessionDetailsDto get(@PathVariable UUID sessionId) {
    return withSessionId(sessionId, () -> SessionDetailsDto.of(getSession.execute(sessionId)));
  }

  @PostMapping({"/sessions/{sessionId}/start", "/sessions/{sessionId}/simulate"})
  ResponseEntity<SessionDetailsDto> start(@PathVariable UUID sessionId) {
    return withSessionId(
        sessionId,
        () ->
            ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(SessionDetailsDto.of(startSimulation.execute(sessionId))));
  }

  static <T> T withSessionId(UUID sessionId, Supplier<T> action) {
    try (MDC.MDCCloseable ignored = MDC.putCloseable("sessionId", sessionId.toString())) {
      return action.get();
    }
  }
}
