# othello-ai

An Othello (Reversi) game in JavaFX with four computer players, from a simple
MiniMax up to an AlphaZero-style engine: Monte Carlo tree search guided by a
neural network that learned from self-play. Everything is plain Java 8 with no
libraries beyond JavaFX. The neural network, its training, and the search are
all written from scratch.

![The game window](screenshot.png)

## Running it

The code is one package, `othelloai`, so the folder must be named `othelloai`
and sit inside a source root (for example `src/othelloai`). It needs a Java 8
JDK that includes JavaFX, such as Liberica "Full" JDK 8.

In IntelliJ, run `App`. From a terminal, in the folder that contains
`othelloai`:

```
javac -d out othelloai/*.java
cp othelloai/*.png othelloai/network.weights out/othelloai/
java -cp out othelloai.App
```

Pick a mode for each color and press **Apply Settings**. Ben (White) moves
first. Valid squares are highlighted on a human's turn, the last move is
shaded, and the label under the score shows what the computer found (how many
simulations it ran and its estimated chance of winning, or the exact final
score once it has solved the endgame).

## The computer players

| Mode | How it picks a move |
| --- | --- |
| MiniMax | The original AI: looks 3 moves ahead and scores boards with a table of square weights. Kept as the baseline. |
| MCTS | Classic Monte Carlo tree search. Knows no strategy at all; it judges a position by playing random games from it. |
| MCTS + strategy | The same search, but positions are judged by hand-written Othello knowledge (mobility, corners, stable edges, frontier) instead of random games. |
| AlphaZero | The same search again, but positions are judged by a neural network trained from self-play games. |

The three tree-search modes are one class, `MonteCarloSearch`, with a different
`Evaluator` plugged in. Each thinks for at most 1.5 seconds per move. All three
also switch to an exact endgame solver when 14 or fewer squares are empty, so
from there on they play the provably best move. (If a position is too big to
solve within the solver's limit, the engine falls back to its normal search.)

The piece pictures are Ben (White) and Tom (Black).

## How strong are they?

Measured with `Arena` on a 10-core Apple M5 laptop. Every game starts with 6
random moves, and each random opening is played twice with the colors swapped.
Results are wins-ties-losses for the engine named first.

| Match | Games | Result |
| --- | --- | --- |
| MCTS (0.3 s per move) vs MiniMax | 100 | 81-4-15 |
| MCTS + strategy (3,000 simulations per move) vs MiniMax | 200 | 200-0-0 |
| AlphaZero (400 simulations per move) vs MiniMax | 100 | 100-0-0 |
| MCTS + strategy (3,000 simulations) vs MCTS (20,000 simulations) | 100 | 99-0-1 |
| AlphaZero (400 simulations) vs MCTS (20,000 simulations) | 100 | 97-1-2 |
| AlphaZero vs MCTS + strategy, 400 simulations each | 40 | 33-1-6 |
| AlphaZero (8 threads) vs MCTS + strategy (1 thread), 0.5 s per move each | 20 | 6-2-12 |
| AlphaZero (8 threads) vs MCTS + strategy (1 thread), 1.5 s per move each, as in the game | 12 | 4-1-7 |

What the numbers say:

- MCTS + strategy and AlphaZero beat the original MiniMax in every game, even
  with far fewer simulations than they get in the real game. Plain MCTS,
  which knows no strategy, wins about four games in five.
- Simulation for simulation, the neural network is the best judge of a
  position: it clearly beats the hand-written evaluator when both get 400
  simulations.
- Given equal *time*, MCTS + strategy came out ahead in both timed matches:
  19 wins to AlphaZero's 10, with 3 ties, over 32 games. That is a small
  sample, so read it as "probably somewhat stronger", not as settled. The
  reason is speed. The network takes about half a millisecond to judge one
  position, so even on 8 threads AlphaZero runs about 12,000 simulations in
  its 1.5 seconds, while the hand-written evaluator is so cheap that
  MCTS + strategy reaches its limit of 400,000 on one thread.

## How the AlphaZero engine works

**Search.** `MonteCarloSearch` grows a tree one simulation at a time. Each
simulation walks down from the current position, choosing at every step the
move with the best mix of "has done well so far" and "the evaluator likes it
but it has not been tried much" (AlphaZero's PUCT formula). When it reaches a
position that is not in the tree, it adds it, asks the evaluator for a value
and for move priors, and passes the value back up the path. The move played is
the one that was visited most.

**Network.** `NeuralNetwork` is a small residual convolutional network (a
3x3 convolution, two residual blocks of 32 channels, then a policy head and a
value head; about 50,000 weights). Its input is three 8x8 planes: my pieces,
the opponent's pieces, and my valid moves. It outputs a score for every
square and a single number for who is winning. Forward and backward passes
are written by hand over plain `float` arrays.

**Training.** `Trainer` produces `network.weights`:

1. *Head start.* 5,000 games are played by the search using the hand-written
   evaluator. The network is trained to predict which moves that search
   preferred and who won each game.
2. *Self-play.* The network then plays itself. Every position is stored with
   the search's visit counts and the final result, the network is trained on
   them, and the updated network plays the next round.

Step 1 is a shortcut that the real AlphaZero does not take: AlphaZero starts
from a random network and learns from self-play alone. That takes far more
computing than a laptop has in an hour, so this project gives the network a
teacher first (closer to the original AlphaGo) and then continues with
self-play. Running the trainer with 0 teacher games does pure self-play from a
random network.

To retrain (about an hour on a 10-core laptop; delete the old weights file
first, or the trainer continues from it):

```
java -cp out othelloai.Trainer othelloai/network.weights 5000 8000 4 400 500
```

To measure engines against each other without the window:

```
java -cp out othelloai.Arena heuristic:20000 minimax 200
```

## Class overview

The game itself follows the same design as the original project.

- `App` starts JavaFX; `PaneOrganizer` lays out the board and the menu.
- `Controls` is the menu. `SetupGame` creates the board, the referee and the
  players, and is the only class that knows which engine each mode uses.
- `Referee` runs the turns with a `Timeline` and owns the labels.
- `Board` stores the pieces, knows the rules, and draws itself.
- `Player` is the interface the referee talks to. `HumanPlayer` waits for a
  click. `ComputerPlayer` asks its `Engine` for a move.

The engines:

- `Engine` is the interface for anything that picks a move: `MinimaxEngine`
  and `MonteCarloSearch`.
- `Position` is the board as two 64-bit numbers, which makes finding moves and
  flipping pieces a few shifts instead of loops.
- `SearchNode` is one position in the search tree.
- `Evaluator` is the interface the search uses to judge a position:
  `RolloutEvaluator`, `HeuristicEvaluator` and `NetworkEvaluator`.
- `EndgameSolver` is an alpha-beta search to the end of the game.
- `NeuralNetwork` and `NetworkBuffers` are the network and one thread's
  scratch space for running it.
- `Trainer`, `TrainingExample` and `Arena` are the command-line tools for
  training and measuring; the game does not use them.

## Design choices

- **Two interfaces instead of special cases.** The referee only knows
  `Player`, a `ComputerPlayer` only knows `Engine`, and the search only knows
  `Evaluator`. Adding the neural network needed no change to the search, and
  adding the search needed no change to the referee.
- **Thinking happens off the JavaFX thread.** A search that takes over a
  second would freeze the window, so `ComputerPlayer` runs its engine on a
  background daemon thread and places the piece with `Platform.runLater`. Each
  turn has a number; if Reset or Apply Settings is pressed while an engine is
  thinking, the number moves on and the late answer is thrown away.
- **Passes.** `Position.play` returns the position with whoever really moves
  next, so a skipped turn never appears in the tree. Each `SearchNode` keeps
  its results from its own mover's point of view and compares movers when
  passing results up, instead of assuming the players alternate.
- **Exact endings.** Inside the tree, any position with 6 or fewer empty
  squares is solved outright instead of being judged, and at 14 or fewer the
  engine tries to solve the whole game and plays the solved best move.

## Known limitations

- **The network had a teacher.** As described above, it is not a pure
  "from zero" AlphaZero.
- **Self-play did not measurably improve the network.** After the head start
  the network played 1,600 self-play games in 4 rounds. The final network
  scored 55-2-63 against the head-start network over 120 games, which is no
  real difference. At 200 simulations per move the network's own games are
  probably no better than the teacher's games it had already learned from;
  real gains would need far more self-play than an hour allows.
- **AlphaZero is probably not the strongest mode.** It needs the fewest
  simulations, but at equal thinking time MCTS + strategy won more of the
  32 timed games (see the results above).
- **The timed results depend on the computer.** The matches measured in
  simulations do not, and can be repeated exactly with `Arena`.
- **The AlphaZero mode uses up to 8 processor threads** while it thinks; the
  other modes use one.
- The hand-written evaluator's weights were tuned by a short series of
  matches against itself, not by anything rigorous.
- The checks used while building this (the bitboard rules compared with the
  original `Board` rules over 1.2 million random moves, the endgame solver
  compared with a brute-force search on 500 positions, a numerical check of
  the network's gradients, and automated runs of the window) were run from
  throwaway harnesses that are not in this repository.
