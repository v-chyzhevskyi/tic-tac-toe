package com.tictactoe.engine.app;

import com.tictactoe.engine.domain.Game;
import com.tictactoe.engine.domain.MoveConfirmation;
import com.tictactoe.engine.domain.Player;
import com.tictactoe.engine.domain.SubmitResult;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.ToIntFunction;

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

  /** Submits move {@code seq}: sending the identical move again returns its confirmation. */
  public MoveConfirmation execute(UUID gameId, int seq, Player player, int row, int col) {
    return submit(gameId, game -> seq, player, row, col);
  }

  /**
   * Submits the game's next move, numbered inside the atomic update. Without a number a resend
   * cannot be told from a new move, so only {@link #execute} is safe to retry.
   */
  public MoveConfirmation executeNext(UUID gameId, Player player, int row, int col) {
    return submit(gameId, game -> game.lastSeq() + 1, player, row, col);
  }

  private MoveConfirmation submit(
      UUID gameId, ToIntFunction<Game> seq, Player player, int row, int col) {
    AtomicReference<MoveConfirmation> confirmation = new AtomicReference<>();
    games.update(
        gameId,
        game -> {
          SubmitResult result =
              game.submit(seq.applyAsInt(game), player, row, col, clock.instant());
          confirmation.set(result.confirmation());
          return result.game();
        });
    return confirmation.get();
  }
}
