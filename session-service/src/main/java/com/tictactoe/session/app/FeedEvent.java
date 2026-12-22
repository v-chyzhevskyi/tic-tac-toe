package com.tictactoe.session.app;

import com.tictactoe.session.domain.Cell;
import com.tictactoe.session.domain.ConfirmedMove;
import com.tictactoe.session.domain.ErrorReason;
import com.tictactoe.session.domain.GameStatus;
import com.tictactoe.session.domain.Player;
import com.tictactoe.session.domain.Session;
import com.tictactoe.session.domain.SimulationState;
import java.util.List;

/** What the live feed sends to a subscriber (events.md). */
public sealed interface FeedEvent {

  /** One confirmed move, with the engine's game status right after it. */
  record Move(ConfirmedMove move, GameStatus gameStatus) implements FeedEvent {}

  /** Terminal: the engine declared a win or a draw. */
  record Finished(GameStatus gameStatus, Player winner, List<Cell> winningLine)
      implements FeedEvent {}

  /** Terminal: the session errored. */
  record Errored(ErrorReason reason) implements FeedEvent {}

  /** The terminal event of an ended session. */
  static FeedEvent terminalOf(Session session) {
    if (session.state() == SimulationState.FINISHED) {
      return new Finished(session.gameStatus(), session.winner(), session.winningLine());
    }
    if (session.state() == SimulationState.ERRORED) {
      return new Errored(session.error());
    }
    throw new IllegalStateException("session has not ended");
  }

  /** Move {@code seq} of the session: only the last confirmed move can carry a final status. */
  static Move moveOf(Session session, int seq) {
    List<ConfirmedMove> moves = session.confirmedMoves();
    GameStatus status = seq == moves.size() ? session.gameStatus() : GameStatus.IN_PROGRESS;
    return new Move(moves.get(seq - 1), status);
  }
}
