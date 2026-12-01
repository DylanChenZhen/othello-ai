package othelloai;

import java.util.Arrays;

/**
 * The scratch paper one thread needs to run the neural network: the input
 * planes, the numbers every layer produced, and (for training) how much
 * each of those numbers and each weight should change. The network's
 * weights are shared, but every thread that evaluates or trains gets its
 * own buffers so they never write over each other.
 */
public class NetworkBuffers {

    private float[] input;
    private float[][] trunk; // What each layer of the main stack produced.
    private float[][] trunkDeltas;
    private float[] policyPlanes;
    private float[] policyInput;
    private float[] logits;
    private float[] valuePlane;
    private float[] valueInput;
    private float[] hidden;
    private float[] planeDeltas;
    private float[] denseDeltas;
    private float[] gradient;

    /**
     * Allocates buffers that fit a network.
     * @param network the network these buffers will be used with
     * @param isTraining true to also allocate what training needs
     */
    public NetworkBuffers(NeuralNetwork network, boolean isTraining) {
        int planeSize = Constants.PADDED_SQUARES;
        int layers = 1 + 2 * network.getBlocks();
        this.input = new float[Constants.INPUT_PLANES * planeSize];
        this.trunk = new float[layers][network.getChannels() * planeSize];
        this.policyPlanes = new float[Constants.POLICY_PLANES * planeSize];
        this.policyInput = new float[Constants.POLICY_PLANES * Constants.SQUARE_COUNT];
        this.logits = new float[Constants.SQUARE_COUNT];
        this.valuePlane = new float[planeSize];
        this.valueInput = new float[Constants.SQUARE_COUNT];
        this.hidden = new float[Constants.VALUE_HIDDEN];
        if (isTraining) {
            this.trunkDeltas = new float[layers][network.getChannels() * planeSize];
            this.planeDeltas = new float[Constants.POLICY_PLANES * planeSize];
            this.denseDeltas = new float[Constants.POLICY_PLANES * Constants.SQUARE_COUNT];
            this.gradient = new float[network.getWeights().length];
        }
    }

    /**
     * Writes a position into the input planes. There are three 8x8 planes
     * of ones and zeros: the mover's pieces, the opponent's pieces, and the
     * squares the mover may play. The network never sees colors, only
     * "mine" and "theirs".
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     */
    public void setPosition(long mine, long theirs) {
        Arrays.fill(this.input, 0);
        this.fillPlane(0, mine);
        this.fillPlane(1, theirs);
        this.fillPlane(2, Position.findMoves(mine, theirs));
    }

    /**
     * Sets one input plane from a set of squares.
     * @param plane which plane to fill
     * @param squares one bit per square that should be 1
     */
    private void fillPlane(int plane, long squares) {
        while (squares != 0) {
            int square = Long.numberOfTrailingZeros(squares);
            squares &= squares - 1;
            this.input[plane * Constants.PADDED_SQUARES
                    + NeuralNetwork.getPaddedIndex(square)] = 1;
        }
    }

    // The remaining methods hand the network one buffer each.

    public float[] getInput() {
        return this.input;
    }

    public float[][] getTrunk() {
        return this.trunk;
    }

    public float[][] getTrunkDeltas() {
        return this.trunkDeltas;
    }

    public float[] getPolicyPlanes() {
        return this.policyPlanes;
    }

    public float[] getPolicyInput() {
        return this.policyInput;
    }

    public float[] getLogits() {
        return this.logits;
    }

    public float[] getValuePlane() {
        return this.valuePlane;
    }

    public float[] getValueInput() {
        return this.valueInput;
    }

    public float[] getHidden() {
        return this.hidden;
    }

    public float[] getPlaneDeltas() {
        return this.planeDeltas;
    }

    public float[] getDenseDeltas() {
        return this.denseDeltas;
    }

    public float[] getGradient() {
        return this.gradient;
    }
}
