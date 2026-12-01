package othelloai;

/**
 * An evaluator built from Othello strategy that people have worked out by
 * hand. Counting pieces is a poor guide until the very end, so it looks at
 * what strong players look at instead: how many moves each player has
 * (mobility), who holds the corners, pieces that can never be flipped back,
 * and pieces that are exposed to empty squares.
 *
 * It is thousands of times faster than the neural network, so the search
 * can run far more simulations with it. It is also the "teacher" whose
 * games give the network its first lessons.
 */
public class HeuristicEvaluator implements Evaluator {

    private static final long CORNERS = 0x8100000000000081L;
    private static final long EDGES = 0xFF818181818181FFL;

    // Each corner with the diagonal square next to it (the "X square"), its
    // two edge neighbours (the "C squares"), and the two directions that
    // run along the edges away from it.
    private static final int[] CORNER_SQUARES = {0, 7, 56, 63};
    private static final int[] X_SQUARES = {9, 14, 49, 54};
    private static final int[][] C_SQUARES = {{1, 8}, {6, 15}, {57, 48}, {62, 55}};
    private static final int[][] EDGE_STEPS = {{1, 8}, {-1, 8}, {1, -8}, {-1, -8}};

    private double[] moveScores;

    /**
     * Creates an evaluator with its scratch space.
     */
    public HeuristicEvaluator() {
        this.moveScores = new double[Constants.MAX_MOVES];
    }

    /**
     * Rates each move and scores the position.
     * @param position the position to judge
     * @param moves the valid squares
     * @param priors filled in with how promising each move looks
     * @return how good the position is for the player to move, -1 to 1
     */
    @Override
    public double evaluate(Position position, int[] moves, float[] priors) {
        long mine = position.getMine();
        long theirs = position.getTheirs();
        this.fillPriors(mine, theirs, moves, priors);
        return Math.tanh(this.score(mine, theirs) / Constants.HEURISTIC_SCALE);
    }

    /**
     * Rates the moves. The best single sign of a good move is that it
     * leaves the opponent few replies; corners are great, and squares next
     * to an empty corner are dangerous because they give the corner away.
     * The ratings are turned into shares that add up to 1 with a softmax.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @param moves the valid squares
     * @param priors filled in with each move's share
     */
    private void fillPriors(long mine, long theirs, int[] moves, float[] priors) {
        long empty = ~(mine | theirs);
        double best = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < moves.length; i++) {
            long flips = Position.findFlips(mine, theirs, moves[i]);
            long newMine = mine | flips | (1L << moves[i]);
            long newTheirs = theirs & ~flips;
            int replies = Long.bitCount(Position.findMoves(newTheirs, newMine));
            double score = -Constants.PRIOR_REPLY_WEIGHT * replies
                    + this.rateSquare(moves[i], empty);
            if (replies == 0) {
                score += Constants.PRIOR_PASS_BONUS;
            }
            this.moveScores[i] = score;
            best = Math.max(best, score);
        }

        double total = 0;
        for (int i = 0; i < moves.length; i++) {
            this.moveScores[i] = Math.exp(this.moveScores[i] - best);
            total += this.moveScores[i];
        }
        for (int i = 0; i < moves.length; i++) {
            priors[i] = (float) (this.moveScores[i] / total);
        }
    }

    /**
     * Rates a square by where it is on the board.
     * @param square the square a move would be played on
     * @param empty the empty squares
     * @return a bonus for good squares and a penalty for dangerous ones
     */
    private double rateSquare(int square, long empty) {
        long bit = 1L << square;
        if ((bit & HeuristicEvaluator.CORNERS) != 0) {
            return Constants.PRIOR_CORNER_BONUS;
        }
        for (int corner = 0; corner < HeuristicEvaluator.CORNER_SQUARES.length; corner++) {
            if ((empty & (1L << HeuristicEvaluator.CORNER_SQUARES[corner])) != 0) {
                if (square == HeuristicEvaluator.X_SQUARES[corner]) {
                    return -Constants.PRIOR_X_PENALTY;
                }
                if (square == HeuristicEvaluator.C_SQUARES[corner][0]
                        || square == HeuristicEvaluator.C_SQUARES[corner][1]) {
                    return -Constants.PRIOR_C_PENALTY;
                }
            }
        }
        if ((bit & HeuristicEvaluator.EDGES) != 0) {
            return Constants.PRIOR_EDGE_BONUS;
        }
        return 0;
    }

    /**
     * Scores a position as a weighted sum of strategic features. Every
     * feature is "mine minus theirs", so a positive score favours the
     * player to move.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @return the score, in the heuristic's own units
     */
    private double score(long mine, long theirs) {
        long empty = ~(mine | theirs);
        int empties = Long.bitCount(empty);

        int mobility = Long.bitCount(Position.findMoves(mine, theirs))
                - Long.bitCount(Position.findMoves(theirs, mine));

        // Pieces touching empty squares give the opponent places to move.
        long exposed = Position.findNeighbors(empty);
        int frontier = Long.bitCount(theirs & exposed) - Long.bitCount(mine & exposed);

        int corners = Long.bitCount(mine & HeuristicEvaluator.CORNERS)
                - Long.bitCount(theirs & HeuristicEvaluator.CORNERS);

        int xSquares = 0;
        int cSquares = 0;
        int anchored = 0;
        for (int corner = 0; corner < HeuristicEvaluator.CORNER_SQUARES.length; corner++) {
            long cornerBit = 1L << HeuristicEvaluator.CORNER_SQUARES[corner];
            if ((empty & cornerBit) != 0) {
                xSquares += this.compare(mine, theirs, HeuristicEvaluator.X_SQUARES[corner]);
                cSquares += this.compare(mine, theirs, HeuristicEvaluator.C_SQUARES[corner][0])
                        + this.compare(mine, theirs, HeuristicEvaluator.C_SQUARES[corner][1]);
            } else if ((mine & cornerBit) != 0) {
                anchored += this.countAnchored(mine, corner);
            } else {
                anchored -= this.countAnchored(theirs, corner);
            }
        }

        // Having more pieces only starts to matter as the board fills up.
        double pieceWeight = Constants.PIECE_WEIGHT
                * Math.max(0, Constants.PIECE_COUNT_EMPTIES - empties);
        int pieces = Long.bitCount(mine) - Long.bitCount(theirs);

        return Constants.MOBILITY_WEIGHT * mobility
                + Constants.FRONTIER_WEIGHT * frontier
                + Constants.CORNER_WEIGHT * corners
                - Constants.X_SQUARE_WEIGHT * xSquares
                - Constants.C_SQUARE_WEIGHT * cSquares
                + Constants.ANCHORED_WEIGHT * anchored
                + pieceWeight * pieces;
    }

    /**
     * Says who holds a square.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @param square the square to look at
     * @return 1 if the mover holds it, -1 if the opponent does, else 0
     */
    private int compare(long mine, long theirs, int square) {
        long bit = 1L << square;
        if ((mine & bit) != 0) {
            return 1;
        } else if ((theirs & bit) != 0) {
            return -1;
        }
        return 0;
    }

    /**
     * Counts the pieces joined to a corner in an unbroken line along each
     * of its two edges. Those pieces can never be flipped.
     * @param owner the squares of the player who holds the corner
     * @param corner which corner, as an index into CORNER_SQUARES
     * @return the number of edge pieces anchored to the corner
     */
    private int countAnchored(long owner, int corner) {
        int count = 0;
        for (int direction = 0; direction < 2; direction++) {
            int step = HeuristicEvaluator.EDGE_STEPS[corner][direction];
            int square = HeuristicEvaluator.CORNER_SQUARES[corner] + step;
            for (int i = 1; i < Constants.BOARD_SIZE
                    && (owner & (1L << square)) != 0; i++) {
                count++;
                square += step;
            }
        }
        return count;
    }
}
