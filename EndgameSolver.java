package othelloai;

/**
 * Plays the end of the game perfectly. Once few squares are empty, there
 * are few enough ways for the game to finish that every one can be tried,
 * so no guessing is needed. This is an alpha-beta search (MiniMax that
 * skips branches which cannot change the answer) that runs all the way to
 * the final piece count.
 */
public class EndgameSolver {

    private static final long CORNERS = 0x8100000000000081L;

    private long nodeLimit;
    private long nodeCount;
    private boolean isAborted;
    private int bestScore;

    // Scratch space for sorting moves, one row per number of empty squares,
    // so the recursion never has to allocate memory.
    private long[][] sortedMine;
    private long[][] sortedTheirs;
    private int[][] sortedKeys;

    /**
     * Creates a solver with its scratch space.
     */
    public EndgameSolver() {
        int rows = Constants.SQUARE_COUNT + 1;
        this.sortedMine = new long[rows][Constants.MAX_MOVES];
        this.sortedTheirs = new long[rows][Constants.MAX_MOVES];
        this.sortedKeys = new int[rows][Constants.MAX_MOVES];
    }

    /**
     * Works out the final score with perfect play from both players.
     * @param position the position to solve
     * @return the mover's final pieces minus the other player's
     */
    public int solve(Position position) {
        this.nodeLimit = Long.MAX_VALUE;
        this.nodeCount = 0;
        this.isAborted = false;
        return this.search(position.getMine(), position.getTheirs(),
                -Constants.SQUARE_COUNT, Constants.SQUARE_COUNT, false);
    }

    /**
     * Finds the move that leads to the best possible final score. Gives up
     * if the position turns out to be too big to solve quickly.
     * @param position the position to solve; the mover must have a move
     * @param nodeLimit how many positions may be looked at before giving up
     * @return the best square, or NO_SQUARE if the solver gave up
     */
    public int findBestMove(Position position, long nodeLimit) {
        this.nodeLimit = nodeLimit;
        this.nodeCount = 0;
        this.isAborted = false;
        long mine = position.getMine();
        long theirs = position.getTheirs();
        int count = this.sortMoves(mine, theirs, Position.findMoves(mine, theirs),
                position.countEmpties());
        long[] nextMine = this.sortedMine[position.countEmpties()];
        long[] nextTheirs = this.sortedTheirs[position.countEmpties()];

        int bestSquare = Constants.NO_SQUARE;
        int alpha = -Constants.SQUARE_COUNT - 1;
        for (int i = 0; i < count && !this.isAborted; i++) {
            int score = -this.search(nextTheirs[i], nextMine[i],
                    -Constants.SQUARE_COUNT, -alpha, false);
            if (score > alpha && !this.isAborted) {
                alpha = score;
                // The square played is the one piece that is neither a flip
                // nor already on the board.
                bestSquare = Long.numberOfTrailingZeros(
                        nextMine[i] & ~(mine | theirs));
            }
        }
        if (this.isAborted) {
            return Constants.NO_SQUARE;
        }
        this.bestScore = alpha;
        return bestSquare;
    }

    /**
     * Returns the final score found by the last successful findBestMove.
     * @return the mover's final pieces minus the other player's
     */
    public int getBestScore() {
        return this.bestScore;
    }

    /**
     * The recursive search. Each call answers: with perfect play, what is
     * the final score for the player to move? A score outside the window
     * from alpha to beta is only a bound, which is all the caller needs.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @param alpha the best score the mover is already sure of
     * @param beta the score at which the opponent would avoid this line
     * @param hasPassed whether the previous player just had to pass
     * @return the final score for the player to move
     */
    private int search(long mine, long theirs, int alpha, int beta, boolean hasPassed) {
        this.nodeCount++;
        long moves = Position.findMoves(mine, theirs);
        if (moves == 0) {
            if (hasPassed) {
                return Long.bitCount(mine) - Long.bitCount(theirs);
            }
            return -this.search(theirs, mine, -beta, -alpha, true);
        }
        if (this.nodeCount > this.nodeLimit) {
            this.isAborted = true;
            return 0;
        }

        int empties = Constants.SQUARE_COUNT - Long.bitCount(mine | theirs);
        if (empties <= Constants.SORT_MIN_EMPTIES) {
            // Near the very end sorting costs more than it saves.
            while (moves != 0) {
                int square = Long.numberOfTrailingZeros(moves);
                moves &= moves - 1;
                long flips = Position.findFlips(mine, theirs, square);
                int score = -this.search(theirs & ~flips, mine | flips | (1L << square),
                        -beta, -alpha, false);
                if (score > alpha) {
                    alpha = score;
                    if (alpha >= beta) {
                        return alpha;
                    }
                }
            }
            return alpha;
        }

        int count = this.sortMoves(mine, theirs, moves, empties);
        long[] nextMine = this.sortedMine[empties];
        long[] nextTheirs = this.sortedTheirs[empties];
        for (int i = 0; i < count && !this.isAborted; i++) {
            int score = -this.search(nextTheirs[i], nextMine[i], -beta, -alpha, false);
            if (score > alpha) {
                alpha = score;
                if (alpha >= beta) {
                    return alpha;
                }
            }
        }
        return alpha;
    }

    /**
     * Plays every move and sorts the results so the most promising come
     * first: moves that leave the opponent the fewest replies, with a bonus
     * for taking a corner. Trying good moves first lets alpha-beta skip far
     * more of the tree.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @param moves the valid squares
     * @param empties the number of empty squares, which picks the scratch row
     * @return the number of moves, now stored in the scratch arrays
     */
    private int sortMoves(long mine, long theirs, long moves, int empties) {
        long[] nextMine = this.sortedMine[empties];
        long[] nextTheirs = this.sortedTheirs[empties];
        int[] keys = this.sortedKeys[empties];
        int count = 0;
        while (moves != 0) {
            int square = Long.numberOfTrailingZeros(moves);
            moves &= moves - 1;
            long flips = Position.findFlips(mine, theirs, square);
            long newMine = mine | flips | (1L << square);
            long newTheirs = theirs & ~flips;
            int key = Long.bitCount(Position.findMoves(newTheirs, newMine));
            if (((1L << square) & EndgameSolver.CORNERS) != 0) {
                key -= Constants.CORNER_SORT_BONUS;
            }

            // Insertion sort: slide worse moves along to make room.
            int slot = count;
            while (slot > 0 && keys[slot - 1] > key) {
                keys[slot] = keys[slot - 1];
                nextMine[slot] = nextMine[slot - 1];
                nextTheirs[slot] = nextTheirs[slot - 1];
                slot--;
            }
            keys[slot] = key;
            nextMine[slot] = newMine;
            nextTheirs[slot] = newTheirs;
            count++;
        }
        return count;
    }
}
