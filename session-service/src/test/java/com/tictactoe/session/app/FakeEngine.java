package com.tictactoe.session.app;

import com.tictactoe.session.domain.Board;
import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.Confirmation;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.Mark;
import com.tictactoe.session.domain.MutableClock;
import com.tictactoe.session.domain.Player;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * A scriptable in-test engine. By default it plays honest Tic Tac Toe (rules duplicated here on
 * purpose — the services share no code). Scripted outcomes are served first, per call kind.
 */
final class FakeEngine implements EnginePort {

  static final UUID GAME_ID = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
  private static final int[][] LINES = {
    {0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}
  };

  record Call(int seq, Player player, Cell cell) {}

  private final MutableClock clock;
  private final Duration callDuration;
  final Deque<Supplier<EngineOutcome>> createScript = new ArrayDeque<>();
  final Deque<Supplier<EngineOutcome>> submitScript = new ArrayDeque<>();
  final List<Call> submits = new ArrayList<>();
  final List<Confirmation> applied = new ArrayList<>();
  int creates;

  /** The engine answers Unavailable to every call that starts before this instant. */
  java.time.Instant downUntil = java.time.Instant.MIN;

  /** An outage that begins with the first submit of a given seq. */
  final java.util.Map<Integer, Duration> outageAtSeq = new java.util.HashMap<>();

  /** The engine applies this seq but its answer is lost (Unavailable) the first time. */
  Integer loseConfirmationOfSeq;

  final List<java.time.Instant> attemptStarts = new ArrayList<>();

  /** When set, the engine rules this status on that move instead of computing it. */
  Integer forcedEndSeq;

  GameStatus forcedEndStatus;

  FakeEngine(MutableClock clock, Duration callDuration) {
    this.clock = clock;
    this.callDuration = callDuration;
  }

  @Override
  public EngineOutcome createGame() {
    creates++;
    attemptStarts.add(clock.instant());
    boolean down = clock.instant().isBefore(downUntil);
    clock.advance(callDuration);
    if (down) {
      return new EngineOutcome.Unavailable("down");
    }
    return createScript.isEmpty() ? new EngineOutcome.Created(GAME_ID) : createScript.poll().get();
  }

  @Override
  public EngineOutcome submitMove(UUID gameId, int seq, Player player, Cell cell) {
    submits.add(new Call(seq, player, cell));
    attemptStarts.add(clock.instant());
    Duration outage = outageAtSeq.remove(seq);
    if (outage != null) {
      downUntil = clock.instant().plus(outage);
    }
    boolean down = clock.instant().isBefore(downUntil);
    clock.advance(callDuration);
    if (down) {
      return new EngineOutcome.Unavailable("down");
    }
    if (loseConfirmationOfSeq != null && loseConfirmationOfSeq == seq) {
      loseConfirmationOfSeq = null;
      apply(seq, player, cell);
      return new EngineOutcome.Unavailable("read timeout");
    }
    if (!submitScript.isEmpty()) {
      return submitScript.poll().get();
    }
    return new EngineOutcome.Confirmed(apply(seq, player, cell));
  }

  /** Applies the move (or replays it, like the real engine's identical-retry rule). */
  Confirmation apply(int seq, Player player, Cell cell) {
    if (seq <= applied.size()) {
      return applied.get(seq - 1);
    }
    Board before = applied.isEmpty() ? Board.empty() : applied.getLast().board();
    Board after = before.with(cell, player);
    Confirmation c = rule(seq, player, cell, after);
    applied.add(c);
    return c;
  }

  private Confirmation rule(int seq, Player player, Cell cell, Board board) {
    if (forcedEndSeq != null && forcedEndSeq == seq) {
      return new Confirmation(seq, player, cell, board, forcedEndStatus, null, null);
    }
    for (int[] line : LINES) {
      Mark m = board.marks().get(line[0]);
      if (m != Mark.EMPTY && m == board.marks().get(line[1]) && m == board.marks().get(line[2])) {
        return new Confirmation(
            seq,
            player,
            cell,
            board,
            GameStatus.WON,
            player,
            List.of(Cell.ofIndex(line[0]), Cell.ofIndex(line[1]), Cell.ofIndex(line[2])));
      }
    }
    GameStatus status = board.emptyCells().isEmpty() ? GameStatus.DRAW : GameStatus.IN_PROGRESS;
    return new Confirmation(seq, player, cell, board, status, null, null);
  }
}
