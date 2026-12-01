package othelloai;

/**
 * The AlphaZero evaluator: it asks the neural network which moves look
 * promising and who is winning. Everything it knows about Othello was
 * learned from games, not written by hand.
 */
public class NetworkEvaluator implements Evaluator {

    private NeuralNetwork network;
    private NetworkBuffers buffers;

    /**
     * Creates an evaluator with its own buffers, so several evaluators can
     * share one network on different threads.
     * @param network the trained network
     */
    public NetworkEvaluator(NeuralNetwork network) {
        this.network = network;
        this.buffers = new NetworkBuffers(network, false);
    }

    /**
     * Makes one evaluator per processor that can be spared, all sharing
     * one network, for a search that judges several positions at once.
     * @param network the trained network
     * @return the evaluators
     */
    public static Evaluator[] createGroup(NeuralNetwork network) {
        int count = Runtime.getRuntime().availableProcessors() - Constants.SPARE_PROCESSORS;
        count = Math.max(1, Math.min(count, Constants.MAX_SEARCH_THREADS));
        Evaluator[] group = new Evaluator[count];
        for (int i = 0; i < count; i++) {
            group[i] = new NetworkEvaluator(network);
        }
        return group;
    }

    /**
     * Runs the network and turns its scores for the valid squares into
     * shares that add up to 1 (a softmax).
     * @param position the position to judge
     * @param moves the valid squares
     * @param priors filled in with how promising each move looks
     * @return how good the position is for the player to move, -1 to 1
     */
    @Override
    public double evaluate(Position position, int[] moves, float[] priors) {
        this.buffers.setPosition(position.getMine(), position.getTheirs());
        double value = this.network.forward(this.buffers);
        float[] logits = this.buffers.getLogits();
        float highest = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < moves.length; i++) {
            highest = Math.max(highest, logits[moves[i]]);
        }
        double total = 0;
        for (int i = 0; i < moves.length; i++) {
            priors[i] = (float) Math.exp(logits[moves[i]] - highest);
            total += priors[i];
        }
        for (int i = 0; i < moves.length; i++) {
            priors[i] /= total;
        }
        return value;
    }
}
