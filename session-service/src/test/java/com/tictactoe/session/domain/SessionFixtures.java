package com.tictactoe.session.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Sessions and engine confirmations built through the real aggregate methods. */
public final class SessionFixtures {

  public static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
  public static final StrategyName RANDOM = new StrategyName("random");
  public static final StrategyName RULE_BASED = new StrategyName("rule-based");
  public static final StrategyName MODEL = new StrategyName("model");
  public static final LanguageModelName MODEL_A = new LanguageModelName("test/model-a");
  public static final LanguageModelName MODEL_B = new LanguageModelName("test/model-b");
  public static final UUID GAME_ID = UUID.fromString("00000000-0000-4000-8000-0000000000a1");

  private SessionFixtures() {}

  public static Session created() {
    return Session.create(UUID.randomUUID(), RULE_BASED, null, RANDOM, null, T0);
  }

  /** A session with a language model for each model player, through the real iff-rules. */
  public static Session createdWithModels(
      StrategyName strategyX,
      LanguageModelName languageModelX,
      StrategyName strategyO,
      LanguageModelName languageModelO) {
    return Session.create(
        UUID.randomUUID(), strategyX, languageModelX, strategyO, languageModelO, T0);
  }

  public static Session running() {
    return created().start(T0.plusSeconds(1)).attachGame(GAME_ID);
  }

  /** X won the top row on move 5: X(0,0) O(1,1) X(0,1) O(2,1) X(0,2). */
  public static Session finished() {
    Session four =
        withMoves(
            running(), new int[] {0, 0}, new int[] {1, 1}, new int[] {0, 1}, new int[] {2, 1});
    return four.record(
        xWinsTopRowMove5(four.lastBoard()), MoveOrigin.strategy(), T0.plusSeconds(30));
  }

  /** A confirmation of move {@code seq} at {@code (row, col)} on top of {@code before}. */
  public static Confirmation confirmation(Board before, int seq, int row, int col) {
    Board after = before.with(new Cell(row, col), Player.ofSeq(seq));
    return new Confirmation(
        seq, Player.ofSeq(seq), new Cell(row, col), after, GameStatus.IN_PROGRESS, null, null);
  }

  /** Records the given cells as moves 1..n, each in progress, each with origin STRATEGY. */
  public static Session withMoves(Session session, int[]... cells) {
    for (int[] cell : cells) {
      session = withMove(session, cell, MoveOrigin.strategy());
    }
    return session;
  }

  /** Records the next move at {@code cell} with {@code origin}. */
  public static Session withMove(Session session, int[] cell, MoveOrigin origin) {
    int seq = session.confirmedMoves().size() + 1;
    return session.record(
        confirmation(session.lastBoard(), seq, cell[0], cell[1]), origin, T0.plusSeconds(10 + seq));
  }

  /** X completes the top row with move 5. */
  public static Confirmation xWinsTopRowMove5(Board before) {
    Board after = before.with(new Cell(0, 2), Player.X);
    return new Confirmation(
        5,
        Player.X,
        new Cell(0, 2),
        after,
        GameStatus.WON,
        Player.X,
        List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2)));
  }
}
