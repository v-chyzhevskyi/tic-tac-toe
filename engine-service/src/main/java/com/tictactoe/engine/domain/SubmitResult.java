package com.tictactoe.engine.domain;

/**
 * The game after a submission and the confirmation to answer. For an identical retry the game is
 * the same instance.
 */
public record SubmitResult(Game game, MoveConfirmation confirmation) {}
