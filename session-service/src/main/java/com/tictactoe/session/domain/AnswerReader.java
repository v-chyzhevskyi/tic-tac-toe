package com.tictactoe.session.domain;

import java.util.Objects;

/**
 * Reads one raw language model answer strictly (ADR-0005, AC-06). After trimming leading and
 * trailing whitespace, the answer must be exactly one JSON object with exactly one property {@code
 * cell}, whose value is a JSON integer 1..9 naming an empty cell; cells are numbered 1–9 row by
 * row. Nothing is ever guessed out of free text. The raw answer never leaves this class: a reason
 * is always the system's own wording.
 *
 * <p>A small hand parser for this one shape, so {@code domain} depends on nothing.
 */
public final class AnswerReader {

  static final String NOT_ONE_CELL = "not a JSON object with one integer cell";

  /** Longest number repeated back in a reason; anything longer is not echoed. */
  private static final int MAX_ECHOED_DIGITS = 3;

  private AnswerReader() {}

  /** The outcome of reading one answer. */
  public sealed interface Reading {

    /** The answer named exactly this empty cell. */
    record Usable(Cell cell) implements Reading {
      public Usable {
        Objects.requireNonNull(cell);
      }
    }

    /**
     * The answer cannot be used; {@code reason} is the system's own wording for the next prompt.
     */
    record Unusable(String reason) implements Reading {
      public Unusable {
        Objects.requireNonNull(reason);
      }
    }
  }

  public static Reading read(String raw, Board board) {
    if (raw == null) {
      return new Reading.Unusable(NOT_ONE_CELL);
    }
    String number = new Parser(raw.strip()).cellNumber();
    if (number == null) {
      return new Reading.Unusable(NOT_ONE_CELL);
    }
    String digits = number.startsWith("-") ? number.substring(1) : number;
    if (digits.length() > MAX_ECHOED_DIGITS) {
      return new Reading.Unusable("the cell is off the board");
    }
    int n = Integer.parseInt(number);
    if (n < 1 || n > 9) {
      return new Reading.Unusable("cell " + n + " is off the board");
    }
    Cell cell = Cell.ofIndex(n - 1);
    if (board.markAt(cell) != Mark.EMPTY) {
      return new Reading.Unusable("cell " + n + " is already taken");
    }
    return new Reading.Usable(cell);
  }

  /** Accepts {@code { ws "cell" ws : ws integer ws }} and nothing else. */
  private static final class Parser {

    private final String text;
    private int pos;

    Parser(String text) {
      this.text = text;
    }

    /** The integer's text, or null when the answer is not exactly that shape. */
    String cellNumber() {
      if (!take('{')) {
        return null;
      }
      skipWhitespace();
      if (!take("\"cell\"")) {
        return null;
      }
      skipWhitespace();
      if (!take(':')) {
        return null;
      }
      skipWhitespace();
      String number = integer();
      if (number == null) {
        return null;
      }
      skipWhitespace();
      if (!take('}') || pos != text.length()) {
        return null;
      }
      return number;
    }

    /** A JSON integer: an optional minus, then 0 or a digit 1–9 followed by digits. */
    private String integer() {
      int start = pos;
      take('-');
      if (take('0')) {
        return text.substring(start, pos);
      }
      if (pos >= text.length() || text.charAt(pos) < '1' || text.charAt(pos) > '9') {
        return null;
      }
      while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') {
        pos++;
      }
      return text.substring(start, pos);
    }

    private void skipWhitespace() {
      while (pos < text.length() && " \t\r\n".indexOf(text.charAt(pos)) >= 0) {
        pos++;
      }
    }

    private boolean take(char c) {
      if (pos < text.length() && text.charAt(pos) == c) {
        pos++;
        return true;
      }
      return false;
    }

    private boolean take(String s) {
      if (text.startsWith(s, pos)) {
        pos += s.length();
        return true;
      }
      return false;
    }
  }
}
