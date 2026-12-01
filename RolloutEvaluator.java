package othelloai;

/**
 * The evaluator of classic Monte Carlo tree search. It knows nothing about
 * Othello strategy: it treats every move as equally promising, and judges
 * a position by playing random moves until the game ends and reporting who
 * won. One random game says very little, but thousands of them averaged
 * inside the search tree say a lot.
 */
public class RolloutEvaluator implements Evaluator {

    private long randomState;

    /**
     * Creates an evaluator with its own random number generator.
     * @param seed any number; different seeds give different random games
     */
    public RolloutEvaluator(long seed) {
        this.randomState = seed * Constants.RANDOM_MULTIPLIER + 1;
    }

    /**
     * Gives every move the same prior and plays one random game.
     * @param position the position to judge
     * @param moves the valid squares
     * @param priors filled in with equal shares
     * @return the result of the random game for the player to move
     */
    @Override
    public double evaluate(Position position, int[] moves, float[] priors) {
        for (int i = 0; i < priors.length; i++) {
            priors[i] = 1.0f / priors.length;
        }

        // "mine" always belongs to the position's mover. isMyTurn tracks
        // whose turn it is in the random game.
        long mine = position.getMine();
        long theirs = position.getTheirs();
        boolean isMyTurn = true;
        boolean hasPassed = false;
        while (true) {
            long moveBits;
            if (isMyTurn) {
                moveBits = Position.findMoves(mine, theirs);
            } else {
                moveBits = Position.findMoves(theirs, mine);
            }
            if (moveBits == 0) {
                if (hasPassed) {
                    break; // Neither player can move, so the game is over.
                }
                hasPassed = true;
            } else {
                hasPassed = false;
                int square = this.pickRandomSquare(moveBits);
                if (isMyTurn) {
                    long flips = Position.findFlips(mine, theirs, square);
                    mine |= flips | (1L << square);
                    theirs &= ~flips;
                } else {
                    long flips = Position.findFlips(theirs, mine, square);
                    theirs |= flips | (1L << square);
                    mine &= ~flips;
                }
            }
            isMyTurn = !isMyTurn;
        }
        return MonteCarloSearch.getOutcomeValue(Long.bitCount(mine) - Long.bitCount(theirs));
    }

    /**
     * Picks one of the set bits at random.
     * @param moveBits the valid squares, with at least one bit set
     * @return a random valid square
     */
    private int pickRandomSquare(long moveBits) {
        // A small "xorshift" generator: much faster than java.util.Random,
        // and its quality is plenty for picking random moves.
        this.randomState ^= this.randomState << 13;
        this.randomState ^= this.randomState >>> 7;
        this.randomState ^= this.randomState << 17;
        int skip = (int) ((this.randomState >>> 33) % Long.bitCount(moveBits));
        for (int i = 0; i < skip; i++) {
            moveBits &= moveBits - 1;
        }
        return Long.numberOfTrailingZeros(moveBits);
    }
}
