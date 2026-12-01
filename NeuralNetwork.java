package othelloai;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Random;

/**
 * The AlphaZero network, written from scratch with plain arrays. It takes
 * a position and produces two things at once: a "policy" (a score for every
 * square, saying how promising a move there looks) and a "value" (who is
 * winning, from -1 to 1).
 *
 * The network is a small residual convolutional network, the same shape
 * AlphaZero uses. A convolution slides a 3x3 window over the board, so
 * each square's new numbers depend on its neighbours; stacking several
 * lets information travel across the whole board. A stack of these (the
 * "trunk") feeds two small "heads", one for the policy and one for the
 * value.
 *
 * Each 8x8 plane is stored inside a 10x10 block with a border of zeros.
 * That way a square's eight neighbours are always at the same eight
 * offsets in the array, even on the edge of the board, and the inner loops
 * are simple runs over consecutive floats.
 *
 * forward() runs the network. backward() works out, for one training
 * example, how every weight should change to make the outputs closer to
 * the targets (backpropagation). All the weights live in one array so they
 * are easy to save, load and update.
 */
public class NeuralNetwork {

    private static final int SIDE = Constants.BOARD_SIZE + 2; // A plane's padded width.
    private static final int FIRST = NeuralNetwork.SIDE + 1; // First real square.
    private static final int SPAN = Constants.PADDED_SQUARES - 2 * NeuralNetwork.FIRST;
    private static final int KERNEL = 9; // Weights in one 3x3 window.

    private int channels;
    private int blocks;
    private float[] weights;

    // Where each layer's weights and biases start inside the weights array.
    private int[] convStarts;
    private int[] convBiasStarts;
    private int policyConvStart;
    private int policyConvBiasStart;
    private int policyDenseStart;
    private int policyDenseBiasStart;
    private int valueConvStart;
    private int valueConvBiasStart;
    private int valueHiddenStart;
    private int valueHiddenBiasStart;
    private int valueOutStart;
    private int valueOutBiasStart;

    /**
     * Creates a network with every weight set to zero.
     * @param channels how many planes each trunk layer produces
     * @param blocks how many residual blocks the trunk has
     */
    public NeuralNetwork(int channels, int blocks) {
        this.channels = channels;
        this.blocks = blocks;
        int layers = 1 + 2 * blocks;
        this.convStarts = new int[layers];
        this.convBiasStarts = new int[layers];

        int next = 0;
        for (int layer = 0; layer < layers; layer++) {
            int inputs = channels;
            if (layer == 0) {
                inputs = Constants.INPUT_PLANES;
            }
            this.convStarts[layer] = next;
            next += channels * inputs * NeuralNetwork.KERNEL;
            this.convBiasStarts[layer] = next;
            next += channels;
        }
        this.policyConvStart = next;
        next += Constants.POLICY_PLANES * channels;
        this.policyConvBiasStart = next;
        next += Constants.POLICY_PLANES;
        this.policyDenseStart = next;
        next += Constants.SQUARE_COUNT * Constants.POLICY_PLANES * Constants.SQUARE_COUNT;
        this.policyDenseBiasStart = next;
        next += Constants.SQUARE_COUNT;
        this.valueConvStart = next;
        next += channels;
        this.valueConvBiasStart = next;
        next += 1;
        this.valueHiddenStart = next;
        next += Constants.VALUE_HIDDEN * Constants.SQUARE_COUNT;
        this.valueHiddenBiasStart = next;
        next += Constants.VALUE_HIDDEN;
        this.valueOutStart = next;
        next += Constants.VALUE_HIDDEN;
        this.valueOutBiasStart = next;
        next += 1;
        this.weights = new float[next];
    }

    /**
     * Gives every weight a small random starting value. The sizes follow
     * "He initialisation", which keeps the numbers flowing through the
     * layers from growing or shrinking. The last layer of each block and
     * of each head starts smaller, so an untrained network begins close to
     * "every move is equally good and the game is even".
     * @param random the source of randomness
     */
    public void randomize(Random random) {
        int layers = 1 + 2 * this.blocks;
        for (int layer = 0; layer < layers; layer++) {
            int inputs = this.channels;
            if (layer == 0) {
                inputs = Constants.INPUT_PLANES;
            }
            double scale = Math.sqrt(2.0 / (inputs * NeuralNetwork.KERNEL));
            if (layer > 0 && layer % 2 == 0) {
                scale *= Constants.SMALL_INIT;
            }
            this.fillRandom(random, this.convStarts[layer], this.convBiasStarts[layer], scale);
        }
        this.fillRandom(random, this.policyConvStart, this.policyConvBiasStart,
                Math.sqrt(2.0 / this.channels));
        this.fillRandom(random, this.policyDenseStart, this.policyDenseBiasStart,
                Constants.SMALL_INIT * Math.sqrt(
                1.0 / (Constants.POLICY_PLANES * Constants.SQUARE_COUNT)));
        this.fillRandom(random, this.valueConvStart, this.valueConvBiasStart,
                Math.sqrt(2.0 / this.channels));
        this.fillRandom(random, this.valueHiddenStart, this.valueHiddenBiasStart,
                Math.sqrt(2.0 / Constants.SQUARE_COUNT));
        this.fillRandom(random, this.valueOutStart, this.valueOutBiasStart,
                Constants.SMALL_INIT * Math.sqrt(1.0 / Constants.VALUE_HIDDEN));
    }

    /**
     * Sets a run of weights to random values.
     * @param random the source of randomness
     * @param start the first weight to set
     * @param end the weight after the last one to set
     * @param scale how large the values should typically be
     */
    private void fillRandom(Random random, int start, int end, double scale) {
        for (int i = start; i < end; i++) {
            this.weights[i] = (float) (random.nextGaussian() * scale);
        }
    }

    /**
     * Returns where a square sits inside a padded 10x10 plane.
     * @param square the square, as row * 8 + col
     * @return its index in the padded plane
     */
    public static int getPaddedIndex(int square) {
        return (square / Constants.BOARD_SIZE + 1) * NeuralNetwork.SIDE
                + square % Constants.BOARD_SIZE + 1;
    }

    /**
     * Runs the network on the position stored in the buffers. Afterwards
     * the buffers hold one policy score ("logit") per square.
     * @param buffers this thread's buffers, with the input already set
     * @return the value of the position for the player to move, -1 to 1
     */
    public float forward(NetworkBuffers buffers) {
        float[][] trunk = buffers.getTrunk();
        this.convolve(buffers.getInput(), Constants.INPUT_PLANES, trunk[0], 0);
        this.rectify(trunk[0], this.channels);
        for (int block = 0; block < this.blocks; block++) {
            float[] blockInput = trunk[2 * block];
            float[] middle = trunk[2 * block + 1];
            float[] blockOutput = trunk[2 * block + 2];
            this.convolve(blockInput, this.channels, middle, 2 * block + 1);
            this.rectify(middle, this.channels);
            this.convolve(middle, this.channels, blockOutput, 2 * block + 2);
            // The "residual" part: the block adds to its input instead of
            // replacing it, which makes deep networks much easier to train.
            for (int i = 0; i < blockOutput.length; i++) {
                blockOutput[i] += blockInput[i];
            }
            this.rectify(blockOutput, this.channels);
        }
        float[] top = trunk[2 * this.blocks];

        // Policy head: squeeze the trunk to a few planes, then one fully
        // connected layer gives a score for every square.
        float[] policyPlanes = buffers.getPolicyPlanes();
        this.mix(top, policyPlanes, Constants.POLICY_PLANES, this.policyConvStart,
                this.policyConvBiasStart);
        this.rectify(policyPlanes, Constants.POLICY_PLANES);
        float[] policyInput = buffers.getPolicyInput();
        this.unpad(policyPlanes, policyInput, Constants.POLICY_PLANES);
        float[] logits = buffers.getLogits();
        for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
            logits[square] = this.weights[this.policyDenseBiasStart + square]
                    + this.dot(this.weights, this.policyDenseStart
                    + square * policyInput.length, policyInput, 0, policyInput.length);
        }

        // Value head: squeeze to one plane, then two fully connected layers
        // end in a single number squashed between -1 and 1.
        float[] valuePlane = buffers.getValuePlane();
        this.mix(top, valuePlane, 1, this.valueConvStart, this.valueConvBiasStart);
        this.rectify(valuePlane, 1);
        float[] valueInput = buffers.getValueInput();
        this.unpad(valuePlane, valueInput, 1);
        float[] hidden = buffers.getHidden();
        float sum = this.weights[this.valueOutBiasStart];
        for (int i = 0; i < Constants.VALUE_HIDDEN; i++) {
            float activation = this.weights[this.valueHiddenBiasStart + i]
                    + this.dot(this.weights, this.valueHiddenStart
                    + i * Constants.SQUARE_COUNT, valueInput, 0, Constants.SQUARE_COUNT);
            hidden[i] = Math.max(0, activation);
            sum += this.weights[this.valueOutStart + i] * hidden[i];
        }
        return (float) Math.tanh(sum);
    }

    /**
     * A 3x3 convolution. Every output plane is a weighted sum of all nine
     * shifted copies of every input plane.
     * @param in the input planes
     * @param inPlanes how many input planes there are
     * @param out the output planes, which are overwritten
     * @param layer which trunk layer's weights to use
     */
    private void convolve(float[] in, int inPlanes, float[] out, int layer) {
        int weightIndex = this.convStarts[layer];
        for (int outPlane = 0; outPlane < this.channels; outPlane++) {
            int outStart = outPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
            float bias = this.weights[this.convBiasStarts[layer] + outPlane];
            for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                out[outStart + i] = bias;
            }
            for (int inPlane = 0; inPlane < inPlanes; inPlane++) {
                int inStart = inPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
                for (int rowStep = -1; rowStep <= 1; rowStep++) {
                    for (int colStep = -1; colStep <= 1; colStep++) {
                        float weight = this.weights[weightIndex++];
                        int shifted = inStart + rowStep * NeuralNetwork.SIDE + colStep;
                        for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                            out[outStart + i] += weight * in[shifted + i];
                        }
                    }
                }
            }
        }
    }

    /**
     * A 1x1 convolution: every output plane is a weighted mix of the
     * input planes, square by square, with no looking at neighbours.
     * @param in the trunk's output planes
     * @param out the output planes, which are overwritten
     * @param outPlanes how many output planes there are
     * @param weightStart where this layer's weights start
     * @param biasStart where this layer's biases start
     */
    private void mix(float[] in, float[] out, int outPlanes, int weightStart,
            int biasStart) {
        for (int outPlane = 0; outPlane < outPlanes; outPlane++) {
            int outStart = outPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
            float bias = this.weights[biasStart + outPlane];
            for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                out[outStart + i] = bias;
            }
            for (int inPlane = 0; inPlane < this.channels; inPlane++) {
                float weight = this.weights[weightStart + outPlane * this.channels + inPlane];
                int inStart = inPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
                for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                    out[outStart + i] += weight * in[inStart + i];
                }
            }
        }
    }

    /**
     * Applies the "ReLU" step that follows every layer: negative numbers
     * become zero. It also puts zeros back in the border columns, which
     * the convolution loops run across and fill with junk.
     * @param planes the planes to fix up
     * @param planeCount how many planes there are
     */
    private void rectify(float[] planes, int planeCount) {
        for (int plane = 0; plane < planeCount; plane++) {
            int start = plane * Constants.PADDED_SQUARES;
            for (int i = NeuralNetwork.FIRST; i < NeuralNetwork.FIRST + NeuralNetwork.SPAN;
                    i++) {
                planes[start + i] = Math.max(0, planes[start + i]);
            }
            for (int row = 1; row <= Constants.BOARD_SIZE; row++) {
                planes[start + row * NeuralNetwork.SIDE] = 0;
                planes[start + row * NeuralNetwork.SIDE + NeuralNetwork.SIDE - 1] = 0;
            }
        }
    }

    /**
     * Copies the real 8x8 squares out of padded planes into one flat list.
     * @param planes the padded planes
     * @param flat where the squares go, plane after plane
     * @param planeCount how many planes there are
     */
    private void unpad(float[] planes, float[] flat, int planeCount) {
        for (int plane = 0; plane < planeCount; plane++) {
            for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
                flat[plane * Constants.SQUARE_COUNT + square] = planes[
                        plane * Constants.PADDED_SQUARES
                        + NeuralNetwork.getPaddedIndex(square)];
            }
        }
    }

    /**
     * Multiplies two runs of numbers pairwise and adds up the results.
     * Four separate totals let the processor work on them at once.
     * @param a the first array
     * @param aStart where the run starts in the first array
     * @param b the second array
     * @param bStart where the run starts in the second array
     * @param length how many numbers are in the run
     * @return the sum of the products
     */
    private float dot(float[] a, int aStart, float[] b, int bStart, int length) {
        float sum0 = 0;
        float sum1 = 0;
        float sum2 = 0;
        float sum3 = 0;
        int i = 0;
        for (; i + 3 < length; i += 4) {
            sum0 += a[aStart + i] * b[bStart + i];
            sum1 += a[aStart + i + 1] * b[bStart + i + 1];
            sum2 += a[aStart + i + 2] * b[bStart + i + 2];
            sum3 += a[aStart + i + 3] * b[bStart + i + 3];
        }
        for (; i < length; i++) {
            sum0 += a[aStart + i] * b[bStart + i];
        }
        return sum0 + sum1 + sum2 + sum3;
    }

    /**
     * Learns from one example. Call forward() on the same buffers first.
     * This compares the network's outputs with the targets, then walks
     * backwards through the layers working out how much each weight
     * contributed to the error. Those amounts are added to the buffers'
     * gradient array; the Trainer uses them to nudge the weights.
     * @param buffers this thread's buffers, holding the forward pass
     * @param value the value forward() returned
     * @param targetPolicy the share of search visits each square received
     * @param targetValue how the game really ended for the player to move
     * @return the loss: how wrong the network was on this example
     */
    public double backward(NetworkBuffers buffers, float value, float[] targetPolicy,
            float targetValue) {
        float[] gradient = buffers.getGradient();
        float[][] trunk = buffers.getTrunk();
        float[][] deltas = buffers.getTrunkDeltas();
        float[] top = trunk[2 * this.blocks];
        float[] topDeltas = deltas[2 * this.blocks];
        Arrays.fill(topDeltas, 0);

        // ----- Policy: compare with the search's visit shares. -----
        // A "softmax" over the valid squares turns the scores into shares.
        float[] logits = buffers.getLogits();
        float[] valid = buffers.getInput();
        int validStart = 2 * Constants.PADDED_SQUARES;
        float highest = Float.NEGATIVE_INFINITY;
        for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
            if (valid[validStart + NeuralNetwork.getPaddedIndex(square)] != 0) {
                highest = Math.max(highest, logits[square]);
            }
        }
        double total = 0;
        for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
            if (valid[validStart + NeuralNetwork.getPaddedIndex(square)] != 0) {
                total += Math.exp(logits[square] - highest);
            }
        }
        double loss = 0;
        float[] policyInput = buffers.getPolicyInput();
        float[] denseDeltas = buffers.getDenseDeltas();
        Arrays.fill(denseDeltas, 0);
        for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
            if (valid[validStart + NeuralNetwork.getPaddedIndex(square)] != 0) {
                double share = Math.exp(logits[square] - highest) / total;
                if (targetPolicy[square] > 0) {
                    loss -= targetPolicy[square] * Math.log(share + Constants.TINY);
                }
                float delta = (float) (share - targetPolicy[square]);
                int rowStart = this.policyDenseStart + square * policyInput.length;
                gradient[this.policyDenseBiasStart + square] += delta;
                for (int i = 0; i < policyInput.length; i++) {
                    gradient[rowStart + i] += delta * policyInput[i];
                    denseDeltas[i] += delta * this.weights[rowStart + i];
                }
            }
        }
        float[] planeDeltas = buffers.getPlaneDeltas();
        this.pad(denseDeltas, policyInput, planeDeltas, Constants.POLICY_PLANES);
        this.mixBackward(top, planeDeltas, Constants.POLICY_PLANES, this.policyConvStart,
                this.policyConvBiasStart, topDeltas, gradient);

        // ----- Value: compare with the real result of the game. -----
        float error = value - targetValue;
        loss += Constants.VALUE_LOSS_WEIGHT * error * error;
        float outDelta = (float) (Constants.VALUE_LOSS_WEIGHT * 2 * error
                * (1 - value * value));
        float[] hidden = buffers.getHidden();
        float[] valueInput = buffers.getValueInput();
        Arrays.fill(denseDeltas, 0, Constants.SQUARE_COUNT, 0);
        gradient[this.valueOutBiasStart] += outDelta;
        for (int i = 0; i < Constants.VALUE_HIDDEN; i++) {
            gradient[this.valueOutStart + i] += outDelta * hidden[i];
            if (hidden[i] > 0) {
                float hiddenDelta = outDelta * this.weights[this.valueOutStart + i];
                int rowStart = this.valueHiddenStart + i * Constants.SQUARE_COUNT;
                gradient[this.valueHiddenBiasStart + i] += hiddenDelta;
                for (int j = 0; j < Constants.SQUARE_COUNT; j++) {
                    gradient[rowStart + j] += hiddenDelta * valueInput[j];
                    denseDeltas[j] += hiddenDelta * this.weights[rowStart + j];
                }
            }
        }
        this.pad(denseDeltas, valueInput, planeDeltas, 1);
        this.mixBackward(top, planeDeltas, 1, this.valueConvStart, this.valueConvBiasStart,
                topDeltas, gradient);

        // ----- Trunk: walk back through the residual blocks. -----
        for (int block = this.blocks - 1; block >= 0; block--) {
            float[] outDeltas = deltas[2 * block + 2];
            float[] middleDeltas = deltas[2 * block + 1];
            float[] inDeltas = deltas[2 * block];
            this.maskDeltas(outDeltas, trunk[2 * block + 2]);
            Arrays.fill(middleDeltas, 0);
            this.convolveBackward(trunk[2 * block + 1], this.channels, outDeltas,
                    2 * block + 2, middleDeltas, gradient);
            this.maskDeltas(middleDeltas, trunk[2 * block + 1]);
            Arrays.fill(inDeltas, 0);
            this.convolveBackward(trunk[2 * block], this.channels, middleDeltas,
                    2 * block + 1, inDeltas, gradient);
            // The block's input also fed straight into its output.
            for (int i = 0; i < inDeltas.length; i++) {
                inDeltas[i] += outDeltas[i];
            }
        }
        this.maskDeltas(deltas[0], trunk[0]);
        this.convolveBackward(buffers.getInput(), Constants.INPUT_PLANES, deltas[0], 0,
                null, gradient);
        return loss;
    }

    /**
     * Undoes the ReLU step for the backward pass: a number that was cut to
     * zero had no effect on the output, so its delta becomes zero. The
     * border squares are always zero, so this clears their junk as well.
     * @param deltas the deltas to fix up
     * @param outputs what the layer produced in the forward pass
     */
    private void maskDeltas(float[] deltas, float[] outputs) {
        for (int i = 0; i < deltas.length; i++) {
            if (outputs[i] <= 0) {
                deltas[i] = 0;
            }
        }
    }

    /**
     * The backward pass of a 3x3 convolution.
     * @param in the planes that went into the layer
     * @param inPlanes how many input planes there are
     * @param outDeltas how much each output number should change
     * @param layer which trunk layer this is
     * @param inDeltas receives how much each input number should change,
     *                 or null if nobody needs to know
     * @param gradient receives how much each weight should change
     */
    private void convolveBackward(float[] in, int inPlanes, float[] outDeltas, int layer,
            float[] inDeltas, float[] gradient) {
        int weightIndex = this.convStarts[layer];
        for (int outPlane = 0; outPlane < this.channels; outPlane++) {
            int outStart = outPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
            float biasSum = 0;
            for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                biasSum += outDeltas[outStart + i];
            }
            gradient[this.convBiasStarts[layer] + outPlane] += biasSum;
            if (biasSum == 0 && this.isZero(outDeltas, outStart)) {
                weightIndex += inPlanes * NeuralNetwork.KERNEL;
                continue; // A plane that was all zeros has nothing to teach.
            }
            for (int inPlane = 0; inPlane < inPlanes; inPlane++) {
                int inStart = inPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
                for (int rowStep = -1; rowStep <= 1; rowStep++) {
                    for (int colStep = -1; colStep <= 1; colStep++) {
                        int shifted = inStart + rowStep * NeuralNetwork.SIDE + colStep;
                        gradient[weightIndex] += this.dot(outDeltas, outStart, in, shifted,
                                NeuralNetwork.SPAN);
                        if (inDeltas != null) {
                            float weight = this.weights[weightIndex];
                            for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                                inDeltas[shifted + i] += weight * outDeltas[outStart + i];
                            }
                        }
                        weightIndex++;
                    }
                }
            }
        }
    }

    /**
     * Checks whether one plane of deltas is entirely zero.
     * @param deltas the deltas to check
     * @param start where the plane's real squares start
     * @return true if every delta in the plane is zero
     */
    private boolean isZero(float[] deltas, int start) {
        for (int i = 0; i < NeuralNetwork.SPAN; i++) {
            if (deltas[start + i] != 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * The backward pass of a 1x1 convolution.
     * @param in the trunk's output planes
     * @param outDeltas how much each output number should change
     * @param outPlanes how many output planes there are
     * @param weightStart where this layer's weights start
     * @param biasStart where this layer's biases start
     * @param inDeltas added to with how much each input should change
     * @param gradient receives how much each weight should change
     */
    private void mixBackward(float[] in, float[] outDeltas, int outPlanes, int weightStart,
            int biasStart, float[] inDeltas, float[] gradient) {
        for (int outPlane = 0; outPlane < outPlanes; outPlane++) {
            int outStart = outPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
            float biasSum = 0;
            for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                biasSum += outDeltas[outStart + i];
            }
            gradient[biasStart + outPlane] += biasSum;
            for (int inPlane = 0; inPlane < this.channels; inPlane++) {
                int index = weightStart + outPlane * this.channels + inPlane;
                int inStart = inPlane * Constants.PADDED_SQUARES + NeuralNetwork.FIRST;
                gradient[index] += this.dot(outDeltas, outStart, in, inStart,
                        NeuralNetwork.SPAN);
                float weight = this.weights[index];
                for (int i = 0; i < NeuralNetwork.SPAN; i++) {
                    inDeltas[inStart + i] += weight * outDeltas[outStart + i];
                }
            }
        }
    }

    /**
     * Puts a flat list of deltas back into padded planes, the reverse of
     * unpad, undoing the ReLU step on the way.
     * @param flat the deltas for the real squares, plane after plane
     * @param outputs what the layer produced, in the same flat order
     * @param planes the padded planes to fill
     * @param planeCount how many planes there are
     */
    private void pad(float[] flat, float[] outputs, float[] planes, int planeCount) {
        Arrays.fill(planes, 0, planeCount * Constants.PADDED_SQUARES, 0);
        for (int plane = 0; plane < planeCount; plane++) {
            for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
                int index = plane * Constants.SQUARE_COUNT + square;
                if (outputs[index] > 0) {
                    planes[plane * Constants.PADDED_SQUARES
                            + NeuralNetwork.getPaddedIndex(square)] = flat[index];
                }
            }
        }
    }

    /**
     * Writes the network to a stream.
     * @param stream where to write
     */
    public void save(OutputStream stream) throws IOException {
        DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(stream));
        out.writeInt(this.channels);
        out.writeInt(this.blocks);
        for (int i = 0; i < this.weights.length; i++) {
            out.writeFloat(this.weights[i]);
        }
        out.flush();
    }

    /**
     * Reads a network that was written with save.
     * @param stream where to read from
     * @return the network
     */
    public static NeuralNetwork load(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(stream));
        NeuralNetwork network = new NeuralNetwork(in.readInt(), in.readInt());
        for (int i = 0; i < network.weights.length; i++) {
            network.weights[i] = in.readFloat();
        }
        return network;
    }

    /**
     * Loads the trained network that ships with the game.
     * @return the network, or null if the weights file is missing
     */
    public static NeuralNetwork loadShipped() {
        try {
            InputStream stream = NeuralNetwork.class.getResourceAsStream(
                    Constants.NETWORK_FILE);
            if (stream == null) {
                return null;
            }
            NeuralNetwork network = NeuralNetwork.load(stream);
            stream.close();
            return network;
        } catch (IOException e) {
            return null;
        }
    }

    // The remaining methods simply read one field.

    public int getChannels() {
        return this.channels;
    }

    public int getBlocks() {
        return this.blocks;
    }

    public float[] getWeights() {
        return this.weights;
    }
}
