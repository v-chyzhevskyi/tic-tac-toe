package com.tictactoe.engine.app;

import com.tictactoe.engine.domain.MoveConfirmation;
import com.tictactoe.engine.domain.Player;
import com.tictactoe.engine.domain.SubmitResult;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Submits a sequenced move. The ADR-0003 checks run inside one atomic per-game update, so
 * concurrent submissions of the same move number serialize (AC-14b).
 */
public class SubmitMove {

  private final GameRepository games;
  private final Clock clock;

  public SubmitMove(GameRepository games, Clock clock) {
    this.games = games;
    this.clock = clock;
  }

  public MoveConfirmation execute(UUID gameId, int seq, Player player, int row, int col) {
    AtomicReference<MoveConfirmation> confirmation = new AtomicReference<>();
    games.update(
        gameId,
        game -> {
          SubmitResult result = game.submit(seq, player, row, col, clock.instant());
          confirmation.set(result.confirmation());
          return result.game();
        });
    return confirmation.get();
  }
}
