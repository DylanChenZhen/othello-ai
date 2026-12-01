package othelloai;

/**
 * The original Othello AI: MiniMax that looks a fixed number of moves ahead
 * and scores boards with the table of square weights. It is kept, working
 * exactly as before, so the new engines have something to be measured
 * against, and so it can still be chosen in the menu.
 */
public class MinimaxEngine implements Engine {

    private int depth;
    private int bestSquare;

    /**
     * Creates the engine.
     * @param depth how many moves ahead to look
     */
    public MinimaxEngine(int depth) {
        this.depth = depth;
    }

    /**
     * Picks the move MiniMax likes best.
     * @param position the position to think about
     * @return the chosen square, as row * 8 + col
     */
    @Override
    public int chooseMove(Position position) {
        this.getBestValue(position.getMine(), position.getTheirs(), this.depth, true);
        return this.bestSquare;
    }

    /**
     * The recursive MiniMax method. It tries each valid move; at the last
     * level it scores the result with the board weights, otherwise it asks
     * what the opponent's best reply is worth and negates it.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @param level how many more moves to look ahead (1 is the base case)
     * @param isRoot whether to remember the best square
     * @return the value of the best move for the player to move
     */
    private int getBestValue(long mine, long theirs, int level, boolean isRoot) {
        long moves = Position.findMoves(mine, theirs);
        if (moves == 0) {
            if (Position.findMoves(theirs, mine) == 0) {
                // A finished game is worth more than any unfinished board.
                int difference = Long.bitCount(mine) - Long.bitCount(theirs);
                return Integer.signum(difference) * Constants.WIN_VALUE;
            }
            // With no valid move the turn is skipped.
            if (level == 1) {
                return this.evaluate(mine, theirs);
            }
            return -this.getBestValue(theirs, mine, level - 1, false);
        }

        boolean hasBest = false;
        int bestValue = 0;
        while (moves != 0) {
            int square = Long.numberOfTrailingZeros(moves);
            moves &= moves - 1;
            long flips = Position.findFlips(mine, theirs, square);
            long newMine = mine | flips | (1L << square);
            long newTheirs = theirs & ~flips;
            int value;
            if (level == 1) {
                value = this.evaluate(newMine, newTheirs);
            } else {
                value = -this.getBestValue(newTheirs, newMine, level - 1, false);
            }
            if (!hasBest || value >= bestValue) {
                hasBest = true;
                bestValue = value;
                if (isRoot) {
                    this.bestSquare = square;
                }
            }
        }
        return bestValue;
    }

    /**
     * Scores a board with the board weights: the weights of one player's
     * squares minus the weights of the other's.
     * @param mine the squares of the player whose point of view to use
     * @param theirs the squares of the other player
     * @return a positive number if "mine" is ahead
     */
    private int evaluate(long mine, long theirs) {
        int value = 0;
        for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
            int weight = Constants.BOARD_WEIGHTS[square / Constants.BOARD_SIZE]
                    [square % Constants.BOARD_SIZE];
            if ((mine & (1L << square)) != 0) {
                value += weight;
            } else if ((theirs & (1L << square)) != 0) {
                value -= weight;
            }
        }
        return value;
    }

    /**
     * Does nothing, because MiniMax answers too quickly to need stopping.
     */
    @Override
    public void cancel() {
        // A search this shallow finishes instantly, so there is nothing to stop.
    }

    /**
     * Describes the search for the analysis label.
     * @return how far ahead the engine looked
     */
    @Override
    public String getSummary() {
        return "looked " + this.depth + " moves ahead";
    }
}
