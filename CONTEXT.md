---
status: Living
updated_at: "2026-12-23"
---

# Domain Context — sdd-tic-tac-toe

## Glossary

- automated player — one of the two sides in a session (X or O) whose moves the system makes, not a person; X always moves first. NOT demo viewer (the person who only watches).
- confirmed move — a move the engine accepted and applied to the board; only such moves are recorded by the session and shown to the demo viewer. NOT proposed move (a move a strategy picked that the engine has not yet confirmed).
- demo viewer — the person on the game page who picks strategies, presses Start and watches the game, but never makes a move. NOT automated player.
- fallback move — a random empty cell that the model strategy picks itself when its language model gave no usable answer within the move's thinking budget; it is chosen before the engine is asked and is always shown as a fallback. NOT a substituted move (the session never makes up a move after the engine fails or refuses; that ends the session as errored).
- game — one Tic Tac Toe match on a 3×3 board whose board, turn and status (in progress / won / draw) are kept only by the engine. NOT session (the wrapper that plays the game out).
- hiring reviewer — an engineer on the hiring team who, in one sitting, reads the code, README and tests and runs the system once to judge engineering judgement. NOT demo viewer (the same engineer acting as the watcher of the page).
- language model — a hosted text-generating model, named in the offered model list, that the model strategy asks for each move of its player. NOT strategy (the model strategy is the rule that asks it and falls back), and NOT engine (a language model's answer is only a proposed move).
- model provider — the outside paid service that runs the language models, reached with the operator's own key. NOT engine (the provider never sees or rules on the game state beyond the board it is shown).
- move number — the ordinal of a move within a game, 1 to 9 with no gaps; a move with a given number is accepted at most once. NOT cell number (a position on the board).
- move origin — what a confirmed move records about where its cell came from: the strategy itself, the language model's answer, or a fallback move, plus, for the model strategy, the number of attempts and the thinking time. NOT move number (the ordinal of the move).
- move — one player's mark (X or O) placed in one empty cell on that player's turn. NOT turn (whose move it is now; a move is the mark actually made).
- operator — whoever starts the system and sets its configuration, including the model provider key and the offered model list: the owner rehearsing the demo, or the hiring reviewer running it. NOT demo viewer (who only uses the page and cannot change configuration).
- session — one run of the simulation: created by pressing Start, it holds the chosen strategies, the log of confirmed moves and the simulation state (created — exists but its game has not started yet / running / finished / errored), and plays out exactly one game. NOT game (the session does not decide whether a move is legal or who won), and NOT a browser login session.
- strategy — a named rule by which an automated player picks its next move (e.g. random — any empty cell; rule-based — win, block, take centre, take a corner; model — ask a chosen language model); chosen separately for each player when the session starts and fixed thereafter. NOT automated player (the strategy is the "brain", the player is the side in the game).
- thinking budget — the most time and attempts the model strategy may spend getting one usable answer from its language model before it makes a fallback move. NOT retry budget (the time the session may spend getting one move confirmed by the engine).
