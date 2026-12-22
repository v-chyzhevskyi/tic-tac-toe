package com.tictactoe.engine.domain;

import java.time.Instant;
import java.util.UUID;

/** Builds games through the real submit path, so fixtures can never hold an impossible state. */
final class GameFixtures {

  static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

  private GameFixtures() {}

  static Game newGame() {
    return Game.create(UUID.fromString("00000000-0000-4000-8000-0000000000a1"), T0);
  }

  /** Applies the given cells in order as moves 1..n, each one second after the previous. */
  static Game withMoves(int[]... cells) {
    Game game = newGame();
    for (int i = 0; i < cells.length; i++) {
      int seq = i + 1;
      game =
          game.submit(seq, Player.ofSeq(seq), cells[i][0], cells[i][1], T0.plusSeconds(seq)).game();
    }
    return game;
  }

  /** X takes the top row on move 5: X(0,0) O(1,1) X(0,1) O(2,1) X(0,2). */
  static Game xWinsTopRow() {
    return withMoves(
        new int[] {0, 0}, new int[] {1, 1}, new int[] {0, 1}, new int[] {2, 1}, new int[] {0, 2});
  }

  /** A full board with no line: X O X / X O O / O X X. */
  static Game draw() {
    return withMoves(
        new int[] {0, 0},
        new int[] {0, 1},
        new int[] {0, 2},
        new int[] {1, 1},
        new int[] {1, 0},
        new int[] {1, 2},
        new int[] {2, 1},
        new int[] {2, 0},
        new int[] {2, 2});
  }
}
