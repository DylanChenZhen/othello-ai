package othelloai;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Teaches the neural network to play, the way AlphaZero learns: by playing
 * games against itself. Every position of every game becomes an example.
 * The network is trained to predict which moves the tree search ended up
 * preferring (so next time the search starts from a better guess) and who
 * finally won (so it can judge positions without playing them out). A
 * better network makes the search stronger, which makes the next games
 * better examples, and so on round and round.
 *
 * To save hours of computing, the very first games are not played by a
 * random network. They are played by the search with the hand-written
 * HeuristicEvaluator, which gives the network a head start, like a student
 * first watching a decent player. After that, all games are self-play.
 *
 * This class has no graphics. Run it from the command line:
 *   java othelloai.Trainer network.weights 5000 8000 4 400 500
 * The numbers are: teacher games, training steps on them, rounds of
 * self-play, games per round, and training steps per round. If the weights
 * file already exists, training continues from it.
 */
public class Trainer {

    private NeuralNetwork network;
    private ArrayList<TrainingExample> examples;
    private ExecutorService pool;
    private int threads;
    private Random random;
    private int[][] symmetries;

    // The Adam optimizer's memory: a running average of each weight's
    // gradient and of its square.
    private float[] gradientAverages;
    private float[] squareAverages;
    private int stepCount;
    private NetworkBuffers[] buffers;

    /**
     * Sets up training for a network.
     * @param network the network to train
     */
    public Trainer(NeuralNetwork network) {
        this.network = network;
        this.examples = new ArrayList<TrainingExample>();
        this.threads = Math.max(1, Runtime.getRuntime().availableProcessors()
                - Constants.SPARE_PROCESSORS);
        this.pool = Executors.newFixedThreadPool(this.threads);
        this.random = new Random(Constants.ARENA_SEED);
        this.gradientAverages = new float[network.getWeights().length];
        this.squareAverages = new float[network.getWeights().length];
        this.buffers = new NetworkBuffers[this.threads];
        for (int i = 0; i < this.threads; i++) {
            this.buffers[i] = new NetworkBuffers(network, true);
        }
        this.setupSymmetries();
    }

    /**
     * Builds the eight ways a board can be turned or mirrored. An Othello
     * position means the same thing in all eight, so every example can be
     * shown to the network eight different ways.
     */
    private void setupSymmetries() {
        this.symmetries = new int[Constants.SYMMETRY_COUNT][Constants.SQUARE_COUNT];
        int last = Constants.BOARD_SIZE - 1;
        for (int symmetry = 0; symmetry < Constants.SYMMETRY_COUNT; symmetry++) {
            for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
                int row = square / Constants.BOARD_SIZE;
                int col = square % Constants.BOARD_SIZE;
                if ((symmetry & 1) != 0) {
                    row = last - row;
                }
                if ((symmetry & 2) != 0) {
                    col = last - col;
                }
                if ((symmetry & 4) != 0) {
                    int swap = row;
                    row = col;
                    col = swap;
                }
                this.symmetries[symmetry][square] = row * Constants.BOARD_SIZE + col;
            }
        }
    }

    /**
     * Plays games on all threads and adds their positions to the examples.
     * Only the most recent examples are kept, so old games played by a
     * weaker network are gradually forgotten.
     * @param gameCount how many games to play
     * @param isTeacher true to use the hand-written evaluator, false for
     *                  the network playing itself
     */
    public void playGames(int gameCount, final boolean isTeacher) throws Exception {
        ArrayList<Future<ArrayList<TrainingExample>>> games =
                new ArrayList<Future<ArrayList<TrainingExample>>>();
        for (int game = 0; game < gameCount; game++) {
            final long seed = this.random.nextLong();
            games.add(this.pool.submit(new Callable<ArrayList<TrainingExample>>() {
                @Override
                public ArrayList<TrainingExample> call() {
                    return Trainer.this.playGame(isTeacher, new Random(seed));
                }
            }));
        }
        for (Future<ArrayList<TrainingExample>> game : games) {
            this.examples.addAll(game.get());
        }
        int extra = this.examples.size() - Constants.MAX_EXAMPLES;
        if (extra > 0) {
            this.examples.subList(0, extra).clear();
        }
    }

    /**
     * Plays one training game and returns its positions as examples.
     * Early moves are picked at random in proportion to their visits, so
     * the games do not all follow the same opening; later moves are the
     * most visited. The last few moves come from the endgame solver, which
     * gives perfect examples for free.
     * @param isTeacher true to use the hand-written evaluator
     * @param gameRandom this game's source of randomness
     * @return the game's positions with their targets
     */
    private ArrayList<TrainingExample> playGame(boolean isTeacher, Random gameRandom) {
        MonteCarloSearch search;
        if (isTeacher) {
            search = new MonteCarloSearch(new HeuristicEvaluator(), Constants.EXPLORATION,
                    Constants.TEACHER_SIMULATIONS, Constants.ARENA_MAX_MILLIS);
        } else {
            search = new MonteCarloSearch(new NetworkEvaluator(this.network),
                    Constants.EXPLORATION, Constants.SELF_PLAY_SIMULATIONS,
                    Constants.ARENA_MAX_MILLIS);
        }
        search.enableNoise(gameRandom);
        EndgameSolver solver = new EndgameSolver();

        ArrayList<TrainingExample> game = new ArrayList<TrainingExample>();
        ArrayList<Integer> movers = new ArrayList<Integer>();
        Position position = Arena.createStart();
        while (position.getMoves() != 0) {
            float[] policy = new float[Constants.SQUARE_COUNT];
            int square;
            if (position.countEmpties() <= Constants.SELF_PLAY_SOLVE_EMPTIES) {
                square = solver.findBestMove(position, Long.MAX_VALUE);
                policy[square] = 1;
            } else {
                SearchNode root = search.search(position);
                int childVisits = root.getVisits() - 1;
                for (int i = 0; i < root.getMoveCount(); i++) {
                    policy[root.getMove(i)] = (float) root.getChildVisits(i) / childVisits;
                }
                square = root.getMove(root.getMostVisitedIndex());
                if (game.size() < Constants.RANDOM_MOVE_PLIES) {
                    square = this.pickByShare(policy, gameRandom);
                }
            }
            game.add(new TrainingExample(position.getMine(), position.getTheirs(), policy));
            movers.add(position.getMover());
            position = position.play(square);
        }

        // Now the result is known, so every position can be labelled with
        // how the game ended for whoever was moving there.
        int finalDifference = position.getDiscDifference();
        for (int i = 0; i < game.size(); i++) {
            int difference = finalDifference;
            if (movers.get(i) != position.getMover()) {
                difference = -finalDifference;
            }
            game.get(i).setValue((float) MonteCarloSearch.getOutcomeValue(difference));
        }
        return game;
    }

    /**
     * Picks a square at random, where a square with twice the share is
     * twice as likely to be picked.
     * @param shares each square's share, adding up to 1
     * @param gameRandom the source of randomness
     * @return the chosen square
     */
    private int pickByShare(float[] shares, Random gameRandom) {
        double target = gameRandom.nextDouble();
        int lastSquare = 0;
        for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
            if (shares[square] > 0) {
                lastSquare = square;
                target -= shares[square];
                if (target < 0) {
                    return square;
                }
            }
        }
        return lastSquare;
    }

    /**
     * Trains the network on random batches of examples.
     * @param steps how many batches to train on
     * @param learningRate how big a nudge each batch gives the weights
     * @return the average loss, which falls as the network learns
     */
    public double train(int steps, final double learningRate) throws Exception {
        double lossTotal = 0;
        final int perThread = Constants.BATCH_SIZE / this.threads;
        for (int step = 0; step < steps; step++) {
            ArrayList<Future<Double>> parts = new ArrayList<Future<Double>>();
            for (int thread = 0; thread < this.threads; thread++) {
                final NetworkBuffers threadBuffers = this.buffers[thread];
                final long seed = this.random.nextLong();
                parts.add(this.pool.submit(new Callable<Double>() {
                    @Override
                    public Double call() {
                        return Trainer.this.addGradients(threadBuffers, perThread,
                                new Random(seed));
                    }
                }));
            }
            for (Future<Double> part : parts) {
                lossTotal += part.get();
            }
            this.updateWeights(perThread * this.threads, learningRate);
        }
        return lossTotal / (steps * perThread * this.threads);
    }

    /**
     * One thread's share of a batch: runs the network forwards and
     * backwards on some random examples, each turned a random way, adding
     * up how the weights should change.
     * @param threadBuffers this thread's buffers
     * @param count how many examples to use
     * @param batchRandom the source of randomness
     * @return the total loss on these examples
     */
    private double addGradients(NetworkBuffers threadBuffers, int count,
            Random batchRandom) {
        Arrays.fill(threadBuffers.getGradient(), 0);
        float[] policy = new float[Constants.SQUARE_COUNT];
        double loss = 0;
        for (int i = 0; i < count; i++) {
            TrainingExample example = this.examples.get(
                    batchRandom.nextInt(this.examples.size()));
            int[] symmetry = this.symmetries[batchRandom.nextInt(Constants.SYMMETRY_COUNT)];
            for (int square = 0; square < Constants.SQUARE_COUNT; square++) {
                policy[symmetry[square]] = example.getPolicy()[square];
            }
            threadBuffers.setPosition(this.transform(example.getMine(), symmetry),
                    this.transform(example.getTheirs(), symmetry));
            float value = this.network.forward(threadBuffers);
            loss += this.network.backward(threadBuffers, value, policy, example.getValue());
        }
        return loss;
    }

    /**
     * Turns or mirrors a set of squares.
     * @param squares one bit per square
     * @param symmetry where each square moves to
     * @return the moved squares
     */
    private long transform(long squares, int[] symmetry) {
        long result = 0;
        while (squares != 0) {
            result |= 1L << symmetry[Long.numberOfTrailingZeros(squares)];
            squares &= squares - 1;
        }
        return result;
    }

    /**
     * Nudges every weight using the gradients the threads added up. This
     * is the "Adam" rule: it follows a running average of the gradient,
     * and takes smaller steps for weights whose gradients are large or
     * jumpy. A little "weight decay" pulls weights toward zero, which
     * stops the network from simply memorising its examples.
     * @param batchSize how many examples the gradients came from
     * @param learningRate how big a nudge to give
     */
    private void updateWeights(int batchSize, double learningRate) {
        this.stepCount++;
        float[] weights = this.network.getWeights();
        double averageFix = 1 - Math.pow(Constants.ADAM_AVERAGE_DECAY, this.stepCount);
        double squareFix = 1 - Math.pow(Constants.ADAM_SQUARE_DECAY, this.stepCount);
        for (int i = 0; i < weights.length; i++) {
            double gradient = 0;
            for (int thread = 0; thread < this.threads; thread++) {
                gradient += this.buffers[thread].getGradient()[i];
            }
            gradient = gradient / batchSize + Constants.WEIGHT_DECAY * weights[i];
            this.gradientAverages[i] = (float) (Constants.ADAM_AVERAGE_DECAY
                    * this.gradientAverages[i]
                    + (1 - Constants.ADAM_AVERAGE_DECAY) * gradient);
            this.squareAverages[i] = (float) (Constants.ADAM_SQUARE_DECAY
                    * this.squareAverages[i]
                    + (1 - Constants.ADAM_SQUARE_DECAY) * gradient * gradient);
            weights[i] -= learningRate * (this.gradientAverages[i] / averageFix)
                    / (Math.sqrt(this.squareAverages[i] / squareFix) + Constants.ADAM_EPSILON);
        }
    }

    /**
     * Saves the network, then plays a short match against the teacher so
     * the log shows whether it is getting stronger.
     * @param file where to save the weights
     * @param label what to call this stage in the log
     */
    private void checkpoint(File file, String label) throws Exception {
        FileOutputStream stream = new FileOutputStream(file);
        this.network.save(stream);
        stream.close();
        System.out.print(label + ": " + this.examples.size() + " examples. ");
        new Arena("network:" + Constants.CHECK_SIMULATIONS,
                "heuristic:" + Constants.CHECK_SIMULATIONS, Constants.CHECK_GAMES,
                this.network).run();
    }

    /**
     * Runs training from the command line; see the class comment.
     * @param args the weights file followed by the five numbers
     */
    public static void main(String[] args) throws Exception {
        File file = new File(args[0]);
        int teacherGames = Integer.parseInt(args[1]);
        int teacherSteps = Integer.parseInt(args[2]);
        int rounds = Integer.parseInt(args[3]);
        int gamesPerRound = Integer.parseInt(args[4]);
        int stepsPerRound = Integer.parseInt(args[5]);

        NeuralNetwork network;
        if (file.exists()) {
            FileInputStream stream = new FileInputStream(file);
            network = NeuralNetwork.load(stream);
            stream.close();
            System.out.println("Continuing from " + file);
        } else {
            network = new NeuralNetwork(Constants.NETWORK_CHANNELS, Constants.NETWORK_BLOCKS);
            network.randomize(new Random(Constants.ARENA_SEED));
        }
        Trainer trainer = new Trainer(network);
        long start = System.currentTimeMillis();

        if (teacherGames > 0) {
            trainer.playGames(teacherGames, true);
            System.out.println("Teacher games done: " + trainer.examples.size()
                    + " examples after " + (System.currentTimeMillis() - start) / 1000 + "s");
            int chunks = Constants.TEACHER_CHUNKS;
            for (int chunk = 0; chunk < chunks; chunk++) {
                // Start with big nudges and finish with small careful ones.
                double rate = Constants.LEARNING_RATE
                        * Math.pow(Constants.FINAL_RATE_FRACTION, (double) chunk / (chunks - 1));
                double loss = trainer.train(teacherSteps / chunks, rate);
                System.out.println("  loss " + String.format("%.3f", loss) + " after "
                        + (System.currentTimeMillis() - start) / 1000 + "s");
            }
            trainer.checkpoint(file, "Teacher");
        }

        for (int round = 1; round <= rounds; round++) {
            trainer.playGames(gamesPerRound, false);
            double loss = trainer.train(stepsPerRound,
                    Constants.LEARNING_RATE * Constants.FINAL_RATE_FRACTION);
            System.out.println("  loss " + String.format("%.3f", loss) + " after "
                    + (System.currentTimeMillis() - start) / 1000 + "s");
            trainer.checkpoint(file, "Self-play round " + round);
        }
        trainer.pool.shutdown();
    }
}
