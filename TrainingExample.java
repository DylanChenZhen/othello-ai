package othelloai;

/**
 * One position from a training game, together with the two answers the
 * network should have given for it: how the search shared its visits among
 * the moves, and how the game finally ended for the player to move.
 */
public class TrainingExample {

    private long mine;
    private long theirs;
    private float[] policy;
    private float value;

    /**
     * Stores an example. The value is filled in later, once the game it
     * came from has finished.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @param policy the share of search visits each square received
     */
    public TrainingExample(long mine, long theirs, float[] policy) {
        this.mine = mine;
        this.theirs = theirs;
        this.policy = policy;
    }

    // The remaining methods simply read or set one field.

    public long getMine() {
        return this.mine;
    }

    public long getTheirs() {
        return this.theirs;
    }

    public float[] getPolicy() {
        return this.policy;
    }

    public float getValue() {
        return this.value;
    }

    public void setValue(float value) {
        this.value = value;
    }
}
