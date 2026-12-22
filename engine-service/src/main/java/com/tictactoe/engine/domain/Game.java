package com.tictactoe.engine.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The engine's game aggregate: an id and its ordered applied moves. Immutable — {@link #submit}
 * returns the next state. Board, status and outcome derive from the last applied move's
 * confirmation.
 */
public final class Game {

  private final UUID id;
  private final List<AppliedMove> moves;
  private final Instant createdAt;

  private Game(UUID id, List<AppliedMove> moves, Instant createdAt) {
    this.id = Objects.requireNonNull(id);
    this.moves = List.copyOf(moves);
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  public static Game create(UUID id, Instant createdAt) {
    return new Game(id, List.of(), createdAt);
  }

  public UUID id() {
    return id;
  }

  public List<AppliedMove> moves() {
    return moves;
  }

  public Instant createdAt() {
    return createdAt;
  }

  /** {@code createdAt} until the first move, then the last applied move's time. */
  public Instant lastActivityAt() {
    return last() == null ? createdAt : last().appliedAt();
  }

  public int lastSeq() {
    return moves.size();
  }

  public Board board() {
    return last() == null ? Board.empty() : last().board();
  }

  public GameStatus status() {
    return last() == null ? GameStatus.IN_PROGRESS : last().status();
  }

  public Player winner() {
    return last() == null ? null : last().winner();
  }

  public List<Cell> winningLine() {
    return last() == null ? null : last().winningLine();
  }

  /**
   * Submits move {@code seq} and runs the ADR-0003 checks in order. Returns the stored confirmation
   * for an identical retry (nothing changes), throws a {@link GameRuleViolation}, or applies the
   * move.
   */
  public SubmitResult submit(int seq, Player player, int row, int col, Instant now) {
    int n = lastSeq();
    if (seq >= 1 && seq <= n) {
      AppliedMove applied = moves.get(seq - 1);
      if (player != applied.player()) {
        throw new OutOfTurnException();
      }
      if (Cell.onBoard(row, col) && applied.cell().equals(new Cell(row, col))) {
        return new SubmitResult(this, applied.confirmation());
      }
      throw new SequenceConflictException();
    }
    if (status() != GameStatus.IN_PROGRESS) {
      throw new GameAlreadyOverException();
    }
    if (seq != n + 1) {
      throw new SequenceConflictException();
    }
    if (player != Player.ofSeq(seq)) {
      throw new OutOfTurnException();
    }
    if (!Cell.onBoard(row, col)) {
      throw new CellOffBoardException();
    }
    Cell cell = new Cell(row, col);
    if (board().markAt(cell) != Mark.EMPTY) {
      throw new CellOccupiedException();
    }
    Board next = board().with(cell, player);
    Outcome outcome = Outcome.of(next);
    MoveConfirmation confirmation =
        new MoveConfirmation(
            id,
            seq,
            player,
            cell,
            next,
            outcome.status(),
            outcome.winner(),
            outcome.winningLine(),
            now);
    List<AppliedMove> appended = new ArrayList<>(moves);
    appended.add(new AppliedMove(seq, player, cell, confirmation));
    return new SubmitResult(new Game(id, appended, createdAt), confirmation);
  }

  private MoveConfirmation last() {
    return moves.isEmpty() ? null : moves.getLast().confirmation();
  }
}
