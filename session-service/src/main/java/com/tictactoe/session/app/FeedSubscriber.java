package com.tictactoe.session.app;

/** Port: one live client of a session's feed (an SSE emitter, in the web adapter). */
public interface FeedSubscriber {

  /** Sends one event. A failure drops this subscriber only. */
  void send(FeedEvent event) throws Exception;

  /** Ends the stream. */
  void complete();
}
