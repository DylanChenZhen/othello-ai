package othelloai;

/**
 * Judges a position for the tree search. An evaluator answers the two
 * questions the search asks about every new position: which moves look
 * promising (the "policy"), and who is winning (the "value"). Swapping the
 * evaluator is what turns plain Monte Carlo tree search into AlphaZero.
 */
public interface Evaluator {

    /**
     * Judges a position where the player to move has at least one move.
     * @param position the position to judge
     * @param moves the valid squares, each as row * 8 + col
     * @param priors filled in with how promising each move looks; the
     *               entries line up with moves and add up to 1
     * @return how good the position is for the player to move, from -1
     *         (certain loss) to 1 (certain win)
     */
    double evaluate(Position position, int[] moves, float[] priors);
}
