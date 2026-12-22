package com.tictactoe.session.app;

import java.util.UUID;

/** Port: plays a started session's game in the background. Returns at once. */
@FunctionalInterface
public interface SimulationLauncher {

  void launch(UUID sessionId);
}
