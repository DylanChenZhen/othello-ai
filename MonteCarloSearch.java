package othelloai;

import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Monte Carlo tree search, the algorithm behind AlphaZero. Instead of
 * looking a fixed number of moves ahead like MiniMax, it grows a tree one
 * "simulation" at a time. Each simulation walks down from the current
 * position, picking at every step the move that best balances looking good
 * so far against not having been tried much, until it reaches a position
 * that is not in the tree yet. That position is added, judged by the
 * Evaluator, and the judgement is passed back up the path. Good moves get
 * visited more and more, so the tree grows deepest where it matters.
 *
 * With a RolloutEvaluator this is classic MCTS; with a NetworkEvaluator it
 * is the AlphaZero search. Near the end of the game the EndgameSolver takes
 * over and plays perfectly.
 *
 * The neural network is slow to run, so the search can also work in
 * batches: it starts several simulations, has their new positions judged on
 * separate threads at the same time, and then finishes them all.
 */
public class MonteCarloSearch implements Engine {

    private Evaluator[] evaluators;
    private ExecutorService pool; // Null when there is only one evaluator.
    private EndgameSolver solver;
    private double exploration;
    private int maxSimulations;
    private long maxMillis;
    private volatile boolean isCancelled;
    private String summary;

    // A batch is a group of simulations whose new positions are judged at
    // the same time. Each slot of these arrays belongs to one of them.
    private SearchNode[][] paths; // The nodes each simulation walked through.
    private int[] depths;
    private int[][] waitingMoves;
    private float[][] waitingPriors;

    // Only used during self-play training, to make games vary.
    private Random noiseRandom;

    /**
     * Creates a search that runs on one thread.
     * @param evaluator what judges new positions
     * @param exploration how strongly to try moves that have few visits
     * @param maxSimulations the most simulations to run for one move
     * @param maxMillis the longest to think about one move, in milliseconds
     */
    public MonteCarloSearch(Evaluator evaluator, double exploration, int maxSimulations,
            long maxMillis) {
        this(new Evaluator[] {evaluator}, exploration, maxSimulations, maxMillis);
    }

    /**
     * Creates a search. It stops at whichever limit it reaches first. With
     * several evaluators, that many positions are judged at once on
     * separate threads, which is worth it when judging is slow (the neural
     * network) and pointless when it is fast.
     * @param evaluators what judges new positions, one per thread to use
     * @param exploration how strongly to try moves that have few visits
     * @param maxSimulations the most simulations to run for one move
     * @param maxMillis the longest to think about one move, in milliseconds
     */
    public MonteCarloSearch(Evaluator[] evaluators, double exploration, int maxSimulations,
            long maxMillis) {
        this.evaluators = evaluators;
        this.exploration = exploration;
        this.maxSimulations = maxSimulations;
        this.maxMillis = maxMillis;
        this.solver = new EndgameSolver();
        this.summary = "";

        int batchSize = evaluators.length;
        this.paths = new SearchNode[batchSize][Constants.SQUARE_COUNT + 1];
        this.depths = new int[batchSize];
        this.waitingMoves = new int[batchSize][];
        this.waitingPriors = new float[batchSize][];
        if (batchSize > 1) {
            // The search thread itself judges one position of each batch.
            // Idle helper threads time out, and they are daemons, so they
            // never keep the program running.
            ThreadPoolExecutor helpers = new ThreadPoolExecutor(batchSize - 1,
                    batchSize - 1, Constants.HELPER_IDLE_SECONDS, TimeUnit.SECONDS,
                    new LinkedBlockingQueue<Runnable>(), (Runnable task) -> {
                        Thread thread = new Thread(task);
                        thread.setDaemon(true);
                        return thread;
                    });
            helpers.allowCoreThreadTimeOut(true);
            this.pool = helpers;
        }
    }

    /**
     * Picks a move: perfectly if the game is close enough to its end to be
     * solved, otherwise the move the tree search visited the most.
     * @param position the position to think about
     * @return the chosen square, as row * 8 + col
     */
    @Override
    public int chooseMove(Position position) {
        this.isCancelled = false;
        if (position.countEmpties() <= Constants.ROOT_SOLVE_EMPTIES) {
            int square = this.solver.findBestMove(position, Constants.ROOT_SOLVE_NODE_LIMIT);
            if (square != Constants.NO_SQUARE) {
                this.summary = "solved the endgame: " + this.describeScore(
                        this.solver.getBestScore());
                return square;
            }
        }
        SearchNode root = this.search(position);
        if (!root.isExpanded()) {
            // The position was too close to the end to need a tree, yet the
            // solver above gave up on it; any valid move will have to do.
            return Long.numberOfTrailingZeros(position.getMoves());
        }
        int best = root.getMostVisitedIndex();
        long winChance = Math.round(50 + 50 * root.getChildValue(best));
        this.summary = root.getVisits() + " simulations, " + winChance + "% to win";
        return root.getMove(best);
    }

    /**
     * Describes a solved final score from the mover's point of view.
     * @param score the mover's final pieces minus the other player's
     * @return a few words such as "wins by 6"
     */
    private String describeScore(int score) {
        if (score > 0) {
            return "wins by " + score;
        } else if (score < 0) {
            return "loses by " + (-score);
        }
        return "a tie";
    }

    /**
     * Grows a search tree from a position until a limit is reached.
     * @param position the position to search from
     * @return the root of the tree, whose children hold the visit counts
     */
    public SearchNode search(Position position) {
        SearchNode root = new SearchNode(position);
        int simulations = this.runBatch(root, 1);
        if (this.noiseRandom != null && root.isExpanded()) {
            this.addNoise(root);
        }
        long deadline = System.nanoTime() + this.maxMillis * Constants.NANOS_PER_MILLI;
        int sinceClockCheck = 0;
        while (simulations < this.maxSimulations && !this.isCancelled
                && !root.isFinished()) {
            int ran = this.runBatch(root, Math.min(this.evaluators.length,
                    this.maxSimulations - simulations));
            simulations += ran;
            sinceClockCheck += ran;
            if (sinceClockCheck >= Constants.CLOCK_CHECK_INTERVAL) {
                sinceClockCheck = 0;
                if (System.nanoTime() > deadline) {
                    break;
                }
            }
        }
        return root;
    }

    /**
     * Runs a batch of simulations. Each one walks down the tree to a new
     * position. The new positions are then judged together, on several
     * threads if there are several, and each judgement is passed back up
     * its path. Only the judging happens on other threads; the tree itself
     * is only ever touched by the thread running the search.
     * @param root the top of the tree
     * @param size the most simulations to run
     * @return how many simulations ran, which is at least 1
     */
    private int runBatch(SearchNode root, int size) {
        int finished = 0;
        int waiting = 0;
        for (int i = 0; i < size; i++) {
            SearchNode[] path = this.paths[waiting];
            int depth = this.descend(root, path);
            if (depth == 0) {
                // The walk ran into a position that is already waiting to
                // be judged, so the batch is as big as it usefully can be.
                break;
            }
            SearchNode leaf = path[depth - 1];
            if (leaf.isFinished() || !this.prepare(leaf, waiting)) {
                this.backUp(path, depth, leaf.getFinalValue());
                finished++;
            } else {
                this.depths[waiting] = depth;
                waiting++;
            }
        }

        double[] values = this.evaluate(waiting);
        for (int slot = 0; slot < waiting; slot++) {
            SearchNode[] path = this.paths[slot];
            path[this.depths[slot] - 1].expand(this.waitingMoves[slot],
                    this.waitingPriors[slot]);
            this.backUp(path, this.depths[slot], values[slot]);
        }
        return finished + waiting;
    }

    /**
     * Walks down the tree from the root, following the most promising move
     * at every step, until it reaches a position that has not been judged
     * or whose result is known exactly. Every node on the way is given a
     * "virtual loss": the simulation is counted at once, as if it had
     * turned out badly for whoever chose to come this way. That steers the
     * other simulations of the same batch down different paths.
     * @param root the top of the tree
     * @param path filled in with the nodes walked through, root first
     * @return how many nodes are on the path, or 0 if the walk ended on a
     *         position that another simulation is already waiting on
     */
    private int descend(SearchNode root, SearchNode[] path) {
        SearchNode node = root;
        int depth = 0;
        path[depth++] = node;
        while (node.isExpanded() && !node.isFinished()) {
            int index = this.selectMove(node);
            SearchNode child = node.getChild(index);
            if (child == null) {
                child = new SearchNode(node.getPosition().play(node.getMove(index)));
                node.setChild(index, child);
            }
            node = child;
            path[depth++] = node;
        }
        if (node.isWaiting()) {
            return 0;
        }
        for (int i = 0; i < depth; i++) {
            path[i].startVisit(this.getVirtualValue(path, i));
        }
        return depth;
    }

    /**
     * Works out the made-up result a node on a path is given while its
     * simulation is unfinished. It is a loss from the point of view of the
     * node above, the one that chose to come this way. Every node keeps its
     * results from its own mover's point of view, so that is a loss here if
     * the same player moves at both nodes and a win here otherwise.
     * @param path the nodes of one simulation, root first
     * @param index which node on the path
     * @return the virtual result for the player to move at that node
     */
    private double getVirtualValue(SearchNode[] path, int index) {
        if (index == 0) {
            return 0; // Nothing chooses the root, so its value does not matter.
        }
        if (path[index].getPosition().getMover()
                == path[index - 1].getPosition().getMover()) {
            return -1;
        }
        return 1;
    }

    /**
     * Passes a simulation's result back up its path, replacing each node's
     * virtual loss. Every node keeps its total from its own mover's point
     * of view, so the result is negated for nodes where the other player
     * moves. Comparing movers (instead of negating at every step) keeps
     * this correct when a pass gives one player two turns in a row.
     * @param path the nodes of the simulation, root first
     * @param depth how many nodes are on the path
     * @param value the result for the player to move at the last node
     */
    private void backUp(SearchNode[] path, int depth, double value) {
        int leafMover = path[depth - 1].getPosition().getMover();
        for (int i = 0; i < depth; i++) {
            double nodeValue = value;
            if (path[i].getPosition().getMover() != leafMover) {
                nodeValue = -value;
            }
            path[i].finishVisit(this.getVirtualValue(path, i), nodeValue);
        }
    }

    /**
     * Judges the positions a batch is waiting on. One is judged on this
     * thread and the rest on helper threads, each with its own evaluator.
     * @param waiting how many slots hold a position to judge
     * @return each position's value for the player to move there
     */
    private double[] evaluate(int waiting) {
        double[] values = new double[waiting];
        ArrayList<Future<Double>> helpers = new ArrayList<Future<Double>>();
        for (int slot = 1; slot < waiting; slot++) {
            int helperSlot = slot;
            helpers.add(this.pool.submit(() -> this.evaluateSlot(helperSlot)));
        }
        if (waiting > 0) {
            values[0] = this.evaluateSlot(0);
        }
        for (int slot = 1; slot < waiting; slot++) {
            try {
                values[slot] = helpers.get(slot - 1).get();
            } catch (InterruptedException | ExecutionException e) {
                throw new IllegalStateException("An evaluator failed", e);
            }
        }
        return values;
    }

    /**
     * Judges the position waiting in one slot with that slot's evaluator.
     * @param slot which slot of the batch
     * @return the position's value for the player to move there
     */
    private double evaluateSlot(int slot) {
        SearchNode leaf = this.paths[slot][this.depths[slot] - 1];
        return this.evaluators[slot].evaluate(leaf.getPosition(), this.waitingMoves[slot],
                this.waitingPriors[slot]);
    }

    /**
     * Picks which move a simulation follows from a node, using AlphaZero's
     * formula. Each move's score is its average result so far plus a bonus
     * that is large for moves the evaluator likes and shrinks as the move
     * collects visits. A move with no visits yet is assumed to be a little
     * worse than its parent, so clearly bad moves are not all tried first.
     * @param node the node to choose from
     * @return an index into the node's moves
     */
    private int selectMove(SearchNode node) {
        double bonusScale = this.exploration * Math.sqrt(node.getVisits());
        double unvisitedValue = node.getValue() - Constants.UNVISITED_PENALTY;
        int best = 0;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < node.getMoveCount(); i++) {
            int visits = node.getChildVisits(i);
            double value = unvisitedValue;
            if (visits > 0) {
                value = node.getChildValue(i);
            }
            double score = value + bonusScale * node.getPrior(i) / (1 + visits);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    /**
     * Looks at a position for the first time. A finished game, or one close
     * enough to its end to be solved, gets its exact result straight away.
     * Anything else is given its list of moves and left waiting for an
     * evaluator.
     * @param node the new node
     * @param slot which slot of the batch the node's moves go in
     * @return true if the node needs judging, false if it is finished
     */
    private boolean prepare(SearchNode node, int slot) {
        Position position = node.getPosition();
        long moveBits = position.getMoves();
        if (moveBits == 0) {
            // Position.play only leaves the mover without a move at the end.
            node.finish(MonteCarloSearch.getOutcomeValue(position.getDiscDifference()));
            return false;
        }
        if (position.countEmpties() <= Constants.LEAF_SOLVE_EMPTIES) {
            node.finish(MonteCarloSearch.getOutcomeValue(this.solver.solve(position)));
            return false;
        }

        int[] moves = new int[Long.bitCount(moveBits)];
        for (int i = 0; i < moves.length; i++) {
            moves[i] = Long.numberOfTrailingZeros(moveBits);
            moveBits &= moveBits - 1;
        }
        this.waitingMoves[slot] = moves;
        this.waitingPriors[slot] = new float[moves.length];
        node.setWaiting(true);
        return true;
    }

    /**
     * Turns a final score into a value from -1 to 1. Winning matters far
     * more than the margin, but a bigger win is still worth a little more.
     * @param discDifference a player's final pieces minus the opponent's
     * @return the value of that result for the player
     */
    public static double getOutcomeValue(int discDifference) {
        if (discDifference == 0) {
            return 0;
        }
        double margin = (1 - Constants.WIN_BASE_VALUE)
                * Math.abs(discDifference) / Constants.SQUARE_COUNT;
        if (discDifference > 0) {
            return Constants.WIN_BASE_VALUE + margin;
        }
        return -Constants.WIN_BASE_VALUE - margin;
    }

    /**
     * Turns on the random noise AlphaZero mixes into the first move of each
     * search during self-play, so that training games explore new ideas.
     * @param random the source of randomness
     */
    public void enableNoise(Random random) {
        this.noiseRandom = random;
    }

    /**
     * Blends random "Dirichlet" noise into the root's priors. The noise is
     * a random set of weights that add up to 1, made by normalising Gamma
     * random numbers.
     * @param root the root node, already expanded
     */
    private void addNoise(SearchNode root) {
        int count = root.getMoveCount();
        double[] noise = new double[count];
        double total = 0;
        for (int i = 0; i < count; i++) {
            noise[i] = this.nextGamma(Constants.NOISE_SHAPE);
            total += noise[i];
        }
        for (int i = 0; i < count; i++) {
            double mixed = (1 - Constants.NOISE_WEIGHT) * root.getPrior(i)
                    + Constants.NOISE_WEIGHT * noise[i] / total;
            root.setPrior(i, (float) mixed);
        }
    }

    /**
     * Draws a Gamma random number with a shape below 1, using the
     * Marsaglia-Tsang method for shape + 1 and then scaling it down.
     * @param shape the shape of the distribution, between 0 and 1
     * @return a positive random number
     */
    private double nextGamma(double shape) {
        double d = shape + 1 - 1.0 / 3;
        double c = 1 / Math.sqrt(9 * d);
        while (true) {
            double x = this.noiseRandom.nextGaussian();
            double v = 1 + c * x;
            if (v > 0) {
                v = v * v * v;
                double u = this.noiseRandom.nextDouble();
                if (Math.log(u) < 0.5 * x * x + d - d * v + d * Math.log(v)) {
                    double boost = Math.pow(this.noiseRandom.nextDouble(), 1 / shape);
                    return Math.max(d * v * boost, Double.MIN_VALUE);
                }
            }
        }
    }

    /**
     * Makes a search that is running on another thread stop early.
     */
    @Override
    public void cancel() {
        this.isCancelled = true;
    }

    /**
     * Describes the last search for the analysis label.
     * @return the simulation count and winning chance, or the solved score
     */
    @Override
    public String getSummary() {
        return this.summary;
    }
}
