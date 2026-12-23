package com.tictactoe.session.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The session aggregate: one automated game, recorded only from engine confirmations. Immutable —
 * every transition returns the next state. The simulation state is kept apart from the game status.
 */
public final class Session {

  private final UUID id;
  private final StrategyName strategyX;
  private final StrategyName strategyO;
  private final LanguageModelName languageModelX;
  private final LanguageModelName languageModelO;
  private final SimulationState state;
  private final UUID gameId;
  private final List<ConfirmedMove> confirmedMoves;
  private final Board lastBoard;
  private final GameStatus gameStatus;
  private final Player winner;
  private final List<Cell> winningLine;
  private final ErrorReason error;
  private final Instant createdAt;
  private final Instant startedAt;
  private final Instant endedAt;

  private Session(
      UUID id,
      StrategyName strategyX,
      StrategyName strategyO,
      LanguageModelName languageModelX,
      LanguageModelName languageModelO,
      SimulationState state,
      UUID gameId,
      List<ConfirmedMove> confirmedMoves,
      Board lastBoard,
      GameStatus gameStatus,
      Player winner,
      List<Cell> winningLine,
      ErrorReason error,
      Instant createdAt,
      Instant startedAt,
      Instant endedAt) {
    this.id = Objects.requireNonNull(id);
    this.strategyX = Objects.requireNonNull(strategyX);
    this.strategyO = Objects.requireNonNull(strategyO);
    requireModelIffModelStrategy(strategyX, languageModelX);
    requireModelIffModelStrategy(strategyO, languageModelO);
    this.languageModelX = languageModelX;
    this.languageModelO = languageModelO;
    this.state = Objects.requireNonNull(state);
    this.gameId = gameId;
    this.confirmedMoves = List.copyOf(confirmedMoves);
    this.lastBoard = Objects.requireNonNull(lastBoard);
    this.gameStatus = Objects.requireNonNull(gameStatus);
    this.winner = winner;
    this.winningLine = winningLine == null ? null : List.copyOf(winningLine);
    this.error = error;
    this.createdAt = Objects.requireNonNull(createdAt);
    this.startedAt = startedAt;
    this.endedAt = endedAt;
  }

  /**
   * A new session. Each player has a language model iff its strategy is {@code model}; anything
   * else is a programming error ({@code CreateSession} refuses it with a typed exception first).
   */
  public static Session create(
      UUID id,
      StrategyName strategyX,
      LanguageModelName languageModelX,
      StrategyName strategyO,
      LanguageModelName languageModelO,
      Instant now) {
    return new Session(
        id,
        strategyX,
        strategyO,
        languageModelX,
        languageModelO,
        SimulationState.CREATED,
        null,
        List.of(),
        Board.empty(),
        GameStatus.IN_PROGRESS,
        null,
        null,
        null,
        now,
        null,
        null);
  }

  /** CREATED → RUNNING. Anything else is refused: a session plays its game once (AC-18). */
  public Session start(Instant now) {
    if (state != SimulationState.CREATED) {
      throw new SessionAlreadyStartedException();
    }
    return copy(SimulationState.RUNNING, gameId, confirmedMoves, null, now, null);
  }

  /** Remembers the engine's game id, once, while running. */
  public Session attachGame(UUID engineGameId) {
    requireRunning();
    if (gameId != null) {
      throw new IllegalStateException("the game id is set once");
    }
    return copy(state, Objects.requireNonNull(engineGameId), confirmedMoves, null, startedAt, null);
  }

  /**
   * Records an engine confirmation with the move's origin. A repeat of an already-recorded move is
   * a no-op that keeps the first origin (AC-13, AC-12 here). A win or draw finishes the session.
   */
  public Session record(Confirmation c, MoveOrigin origin, Instant confirmedAt) {
    requireRunning();
    Objects.requireNonNull(origin);
    int size = confirmedMoves.size();
    if (c.seq() >= 1 && c.seq() <= size) {
      if (confirmedMoves.get(c.seq() - 1).cell().equals(c.cell())) {
        return this;
      }
      throw new IllegalStateException("confirmation contradicts recorded move " + c.seq());
    }
    if (c.seq() != size + 1) {
      throw new IllegalStateException("confirmation out of order: " + c.seq());
    }
    List<ConfirmedMove> moves = new ArrayList<>(confirmedMoves);
    moves.add(new ConfirmedMove(c.seq(), c.player(), c.cell(), confirmedAt, origin));
    boolean over = c.status().isOver();
    return new Session(
        id,
        strategyX,
        strategyO,
        languageModelX,
        languageModelO,
        over ? SimulationState.FINISHED : SimulationState.RUNNING,
        gameId,
        moves,
        c.board(),
        c.status(),
        c.winner(),
        c.winningLine(),
        null,
        createdAt,
        startedAt,
        over ? confirmedAt : null);
  }

  /** RUNNING → ERRORED. The game status stays as last confirmed (AC-12). */
  public Session error(ErrorReason reason, Instant now) {
    requireRunning();
    return copy(
        SimulationState.ERRORED,
        gameId,
        confirmedMoves,
        Objects.requireNonNull(reason),
        startedAt,
        now);
  }

  private static void requireModelIffModelStrategy(
      StrategyName strategy, LanguageModelName languageModel) {
    if (strategy.isModel() != (languageModel != null)) {
      throw new IllegalArgumentException(
          "a player has a language model iff its strategy is " + StrategyName.MODEL);
    }
  }

  private void requireRunning() {
    if (state != SimulationState.RUNNING) {
      throw new IllegalStateException("session is " + state);
    }
  }

  private Session copy(
      SimulationState nextState,
      UUID nextGameId,
      List<ConfirmedMove> moves,
      ErrorReason nextError,
      Instant nextStartedAt,
      Instant nextEndedAt) {
    return new Session(
        id,
        strategyX,
        strategyO,
        languageModelX,
        languageModelO,
        nextState,
        nextGameId,
        moves,
        lastBoard,
        gameStatus,
        winner,
        winningLine,
        nextError,
        createdAt,
        nextStartedAt,
        nextEndedAt);
  }

  public UUID id() {
    return id;
  }

  public StrategyName strategyX() {
    return strategyX;
  }

  public StrategyName strategyO() {
    return strategyO;
  }

  public LanguageModelName languageModelX() {
    return languageModelX;
  }

  public LanguageModelName languageModelO() {
    return languageModelO;
  }

  /** The language model {@code player} is asked, or null when its strategy is not a model. */
  public LanguageModelName languageModelOf(Player player) {
    return player == Player.X ? languageModelX : languageModelO;
  }

  /** Whether the session takes a model-session slot (AC-14). */
  public boolean hasModelPlayer() {
    return strategyX.isModel() || strategyO.isModel();
  }

  public SimulationState state() {
    return state;
  }

  public UUID gameId() {
    return gameId;
  }

  public List<ConfirmedMove> confirmedMoves() {
    return confirmedMoves;
  }

  public Board lastBoard() {
    return lastBoard;
  }

  public GameStatus gameStatus() {
    return gameStatus;
  }

  public Player winner() {
    return winner;
  }

  public List<Cell> winningLine() {
    return winningLine;
  }

  public ErrorReason error() {
    return error;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant startedAt() {
    return startedAt;
  }

  public Instant endedAt() {
    return endedAt;
  }

  /** The player to move next: X on move 1, alternating after. */
  public Player nextPlayer() {
    return Player.ofSeq(confirmedMoves.size() + 1);
  }

  public boolean isEnded() {
    return state == SimulationState.FINISHED || state == SimulationState.ERRORED;
  }
}
