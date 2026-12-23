package com.tictactoe.session.app;

import java.util.Objects;

/**
 * What one provider call came back with, classified by the adapter (ADR-0004). It never carries the
 * provider's error text.
 */
public sealed interface ModelOutcome {

  /** A chat completion with one message, even an empty or refusing one: for the reader to judge. */
  record Answer(String text) implements ModelOutcome {
    public Answer {
      text = text == null ? "" : text;
    }
  }

  /** The provider was temporarily unavailable: one attempt of the thinking budget. */
  record Temporary(Cause cause) implements ModelOutcome {
    public Temporary {
      Objects.requireNonNull(cause);
    }
  }

  /** The provider refuses permanently: the session ends with this reason. */
  record Permanent(Kind kind) implements ModelOutcome {
    public Permanent {
      Objects.requireNonNull(kind);
    }
  }

  /** Any other status, or a 200 that is not a chat completion. */
  record Unexpected() implements ModelOutcome {}

  enum Cause {
    NO_CONNECTION,
    TIMED_OUT,
    RATE_LIMITED,
    SERVER_ERROR,
    OVERLOADED
  }

  enum Kind {
    KEY_REFUSED,
    CREDIT_EXHAUSTED,
    MODEL_UNAVAILABLE
  }
}
