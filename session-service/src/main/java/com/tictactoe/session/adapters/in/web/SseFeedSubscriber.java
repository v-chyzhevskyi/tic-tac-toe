package com.tictactoe.session.adapters.in.web;

import com.tictactoe.session.adapters.in.web.dto.FinishedEventDto;
import com.tictactoe.session.adapters.in.web.dto.MoveEventDto;
import com.tictactoe.session.adapters.in.web.dto.SessionDetailsDto.SessionErrorDto;
import com.tictactoe.session.app.FeedEvent;
import com.tictactoe.session.app.FeedSubscriber;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Puts feed events on the wire as SSE frames: JSON data, an {@code id} only on {@code move}. */
class SseFeedSubscriber implements FeedSubscriber {

  private final SseEmitter emitter;

  SseFeedSubscriber(SseEmitter emitter) {
    this.emitter = emitter;
  }

  @Override
  public void send(FeedEvent event) throws IOException {
    SseEmitter.SseEventBuilder frame =
        switch (event) {
          case FeedEvent.Move move ->
              SseEmitter.event()
                  .id(Integer.toString(move.move().seq()))
                  .name("move")
                  .data(MoveEventDto.of(move), MediaType.APPLICATION_JSON);
          case FeedEvent.Finished finished ->
              SseEmitter.event()
                  .name("finished")
                  .data(FinishedEventDto.of(finished), MediaType.APPLICATION_JSON);
          case FeedEvent.Errored errored ->
              SseEmitter.event()
                  .name("errored")
                  .data(SessionErrorDto.of(errored.reason()), MediaType.APPLICATION_JSON);
        };
    emitter.send(frame);
  }

  /** A keep-alive comment while the stream is idle. */
  void heartbeat() throws IOException {
    emitter.send(SseEmitter.event().comment("keep-alive"));
  }

  @Override
  public void complete() {
    emitter.complete();
  }
}
