package com.tictactoe.engine.domain;

/** A different cell under an applied move number, or a gap. */
public final class SequenceConflictException extends GameRuleViolation {

  public SequenceConflictException() {
    super("Each move number is accepted once and in order.");
  }
}
