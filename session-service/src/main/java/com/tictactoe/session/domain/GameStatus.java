package com.tictactoe.session.domain;

/** The engine's game status, mirrored by the session (session copy). */
public enum GameStatus {
  IN_PROGRESS,
  WON,
  DRAW;

  public boolean isOver() {
    return this != IN_PROGRESS;
  }
}
