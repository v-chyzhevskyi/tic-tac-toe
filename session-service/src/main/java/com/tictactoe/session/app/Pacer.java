package com.tictactoe.session.app;

import java.time.Duration;

/** Port: waits. A seam so the simulation loop runs in tests without real sleeps. */
@FunctionalInterface
public interface Pacer {

  void pause(Duration duration) throws InterruptedException;
}
