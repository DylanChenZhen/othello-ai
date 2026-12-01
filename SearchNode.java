package othelloai;

/**
 * One position in the search tree. A node remembers how many simulations
 * have passed through it and the total of their results, always from the
 * point of view of the player to move at this node. Children are only
 * created when a simulation first walks into them.
 */
public class SearchNode {

    private Position position;
    private int[] moves;
    private float[] priors;
    private SearchNode[] children;
    private int visits;
    private double valueSum;
    private boolean isFinished; // True when the result here is known exactly.
    private double finalValue;
    private boolean isWaiting; // True while an evaluator is judging this node.

    /**
     * Creates a node that has not been looked at yet.
     * @param position the position this node stands for
     */
    public SearchNode(Position position) {
        this.position = position;
    }

    /**
     * Gives the node its moves, which makes its children reachable.
     * @param moves the valid squares in this position
     * @param priors how promising each move looks, lined up with moves
     */
    public void expand(int[] moves, float[] priors) {
        this.moves = moves;
        this.priors = priors;
        this.children = new SearchNode[moves.length];
        this.isWaiting = false;
    }

    /**
     * Marks the node as having an exactly known result, either because the
     * game is over here or because the endgame solver played it out.
     * @param value the result for the player to move at this node
     */
    public void finish(double value) {
        this.isFinished = true;
        this.finalValue = value;
    }

    /**
     * Records that a simulation is on its way through this node, before
     * its result is known. Until then the simulation is counted with a
     * made-up "virtual" result that makes this path look worse, so other
     * simulations started in the meantime explore somewhere else.
     * @param virtualValue the made-up result for the player to move here
     */
    public void startVisit(double virtualValue) {
        this.visits++;
        this.valueSum += virtualValue;
    }

    /**
     * Swaps a simulation's made-up result for its real one.
     * @param virtualValue the made-up result given to startVisit
     * @param value the simulation's real result for the player to move here
     */
    public void finishVisit(double virtualValue, double value) {
        this.valueSum += value - virtualValue;
    }

    /**
     * Returns the average result of the simulations through this node.
     * @return a value from -1 to 1 for the player to move here
     */
    public double getValue() {
        if (this.visits == 0) {
            return 0;
        }
        return this.valueSum / this.visits;
    }

    /**
     * Returns the index of the move with the most simulations, which is the
     * move the search trusts most. Ties go to the better average result.
     * @return an index into this node's moves
     */
    public int getMostVisitedIndex() {
        int best = 0;
        for (int i = 1; i < this.moves.length; i++) {
            int visitGap = this.getChildVisits(i) - this.getChildVisits(best);
            if (visitGap > 0 || (visitGap == 0
                    && this.getChildValue(i) > this.getChildValue(best))) {
                best = i;
            }
        }
        return best;
    }

    /**
     * Returns how many simulations went through one of the moves.
     * @param index an index into this node's moves
     * @return the number of simulations that chose the move
     */
    public int getChildVisits(int index) {
        if (this.children[index] == null) {
            return 0;
        }
        return this.children[index].visits;
    }

    /**
     * Returns how good one of the moves looks to the player to move at this
     * node. The child may belong to either player (a pass keeps the turn),
     * so its value is negated only when the turn really changed.
     * @param index an index into this node's moves
     * @return a value from -1 to 1 for the player to move at this node
     */
    public double getChildValue(int index) {
        SearchNode child = this.children[index];
        if (child == null) {
            return 0;
        }
        if (child.position.getMover() == this.position.getMover()) {
            return child.getValue();
        }
        return -child.getValue();
    }

    // The remaining methods simply read or set one field.

    public Position getPosition() {
        return this.position;
    }

    public boolean isExpanded() {
        return this.moves != null;
    }

    public boolean isFinished() {
        return this.isFinished;
    }

    public boolean isWaiting() {
        return this.isWaiting;
    }

    public void setWaiting(boolean isWaiting) {
        this.isWaiting = isWaiting;
    }

    public double getFinalValue() {
        return this.finalValue;
    }

    public int getMoveCount() {
        return this.moves.length;
    }

    public int getMove(int index) {
        return this.moves[index];
    }

    public float getPrior(int index) {
        return this.priors[index];
    }

    public void setPrior(int index, float prior) {
        this.priors[index] = prior;
    }

    public SearchNode getChild(int index) {
        return this.children[index];
    }

    public void setChild(int index, SearchNode child) {
        this.children[index] = child;
    }

    public int getVisits() {
        return this.visits;
    }
}
