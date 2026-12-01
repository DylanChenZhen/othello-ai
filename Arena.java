package othelloai;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Measures how strong the engines are by making them play each other with
 * no window. Every game starts with a few random moves, because engines
 * that never vary would otherwise play the same game over and over, and
 * each random opening is played twice with the colors swapped so neither
 * engine gets the luckier start.
 *
 * Run it with two engine names and a number of games, for example:
 *   java othelloai.Arena heuristic:20000 minimax 200
 * An engine name is minimax, mcts, heuristic, network, or parallel (the
 * network searched on several threads, as in the game). The number after
 * the colon is its simulations per move, or its thinking time if it ends
 * in "ms". A fourth argument names a weights file for the network engine;
 * without it the network that ships with the game is used.
 */
public class Arena {

    private String firstSpec;
    private String secondSpec;
    private int gameCount;
    private NeuralNetwork network;

    /**
     * Stores the match to play.
     * @param firstSpec the engine whose results are reported
     * @param secondSpec its opponent
     * @param gameCount how many games to play
     * @param network the network that "network" engines use, or null
     */
    public Arena(String firstSpec, String secondSpec, int gameCount,
            NeuralNetwork network) {
        this.firstSpec = firstSpec;
        this.secondSpec = secondSpec;
        this.gameCount = gameCount;
        this.network = network;
    }

    /**
     * Builds an engine from its description.
     * @param spec a name, optionally followed by a colon and a budget
     * @param seed makes each engine's random choices different
     * @return the engine
     */
    private Engine createEngine(String spec, long seed) {
        String[] parts = spec.split(":");
        int simulations = Constants.MAX_SIMULATIONS;
        long millis = Constants.ARENA_MAX_MILLIS;
        if (parts.length > 1 && parts[1].endsWith("ms")) {
            millis = Long.parseLong(parts[1].substring(0, parts[1].length() - 2));
        } else if (parts.length > 1) {
            simulations = Integer.parseInt(parts[1]);
        }

        if (parts[0].equals("minimax")) {
            return new MinimaxEngine(Constants.MINIMAX_DEPTH);
        } else if (parts[0].equals("mcts")) {
            return new MonteCarloSearch(new RolloutEvaluator(seed),
                    Constants.ROLLOUT_EXPLORATION, simulations, millis);
        } else if (parts[0].equals("heuristic")) {
            return new MonteCarloSearch(new HeuristicEvaluator(),
                    Constants.EXPLORATION, simulations, millis);
        } else if (parts[0].equals("network") && this.network != null) {
            return new MonteCarloSearch(new NetworkEvaluator(this.network),
                    Constants.EXPLORATION, simulations, millis);
        } else if (parts[0].equals("parallel") && this.network != null) {
            return new MonteCarloSearch(NetworkEvaluator.createGroup(this.network),
                    Constants.EXPLORATION, simulations, millis);
        }
        throw new IllegalArgumentException("Unknown engine: " + spec);
    }

    /**
     * Plays one game between two engines.
     * @param white the engine playing white, which moves first
     * @param black the engine playing black
     * @param opening the random moves that start the game
     * @return white's final pieces minus black's
     */
    public static int playGame(Engine white, Engine black, int[] opening) {
        Position position = Arena.createStart();
        int ply = 0;
        while (position.getMoves() != 0) {
            int square;
            if (ply < opening.length && Arena.isValid(position, opening[ply])) {
                square = opening[ply];
            } else if (position.getMover() == Constants.WHITE) {
                square = white.chooseMove(position);
            } else {
                square = black.chooseMove(position);
            }
            position = position.play(square);
            ply++;
        }
        if (position.getMover() == Constants.WHITE) {
            return position.getDiscDifference();
        }
        return -position.getDiscDifference();
    }

    /**
     * Makes the starting position, with white to move as in the game.
     * @return the four starting pieces
     */
    public static Position createStart() {
        int middle = Constants.BOARD_SIZE / 2;
        long black = (1L << ((middle - 1) * Constants.BOARD_SIZE + middle - 1))
                | (1L << (middle * Constants.BOARD_SIZE + middle));
        long white = (1L << ((middle - 1) * Constants.BOARD_SIZE + middle))
                | (1L << (middle * Constants.BOARD_SIZE + middle - 1));
        return new Position(white, black, Constants.WHITE);
    }

    /**
     * Makes up a random opening by playing random valid moves.
     * @param random the source of randomness
     * @param length how many moves to make
     * @return the squares played
     */
    public static int[] createOpening(Random random, int length) {
        int[] opening = new int[length];
        Position position = Arena.createStart();
        for (int ply = 0; ply < length; ply++) {
            long moves = position.getMoves();
            if (moves == 0) {
                opening[ply] = Constants.NO_SQUARE;
            } else {
                int skip = random.nextInt(Long.bitCount(moves));
                for (int i = 0; i < skip; i++) {
                    moves &= moves - 1;
                }
                opening[ply] = Long.numberOfTrailingZeros(moves);
                position = position.play(opening[ply]);
            }
        }
        return opening;
    }

    /**
     * Checks whether an opening move can be played in a position.
     * @param position the position to check
     * @param square the square the opening wants to play
     * @return true if the square is a valid move
     */
    private static boolean isValid(Position position, int square) {
        return square != Constants.NO_SQUARE && (position.getMoves() & (1L << square)) != 0;
    }

    /**
     * Plays the whole match on several threads and prints the result.
     */
    public void run() throws Exception {
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors()
                - Constants.SPARE_PROCESSORS);
        if (this.firstSpec.startsWith("parallel") || this.secondSpec.startsWith("parallel")) {
            // A parallel engine uses the processors itself, so its games
            // are played one at a time to keep thinking times fair.
            threads = 1;
        }
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        ArrayList<Future<Integer>> results = new ArrayList<Future<Integer>>();
        Random random = new Random(Constants.ARENA_SEED);
        int[] opening = null;
        for (int game = 0; game < this.gameCount; game++) {
            // Each opening is used for two games, one with each color.
            boolean isFirstWhite = game % 2 == 0;
            if (isFirstWhite) {
                opening = Arena.createOpening(random, Constants.ARENA_OPENING_PLIES);
            }
            final int[] gameOpening = opening;
            final long seed = game;
            results.add(pool.submit(new Callable<Integer>() {
                @Override
                public Integer call() {
                    Engine first = Arena.this.createEngine(Arena.this.firstSpec, seed);
                    Engine second = Arena.this.createEngine(Arena.this.secondSpec, -seed - 1);
                    if (isFirstWhite) {
                        return Arena.playGame(first, second, gameOpening);
                    }
                    return -Arena.playGame(second, first, gameOpening);
                }
            }));
        }

        int wins = 0;
        int ties = 0;
        int losses = 0;
        long margin = 0;
        for (Future<Integer> result : results) {
            int difference = result.get();
            margin += difference;
            if (difference > 0) {
                wins++;
            } else if (difference < 0) {
                losses++;
            } else {
                ties++;
            }
        }
        pool.shutdown();
        System.out.println(this.firstSpec + " vs " + this.secondSpec + ": " + wins
                + " wins, " + ties + " ties, " + losses + " losses, average margin "
                + String.format("%.1f", (double) margin / this.gameCount) + " pieces");
    }

    /**
     * Runs a match from the command line; see the class comment.
     * @param args two engine names, the number of games, and optionally a
     *             weights file
     */
    public static void main(String[] args) throws Exception {
        NeuralNetwork network = NeuralNetwork.loadShipped();
        if (args.length > 3) {
            FileInputStream stream = new FileInputStream(args[3]);
            network = NeuralNetwork.load(stream);
            stream.close();
        }
        new Arena(args[0], args[1], Integer.parseInt(args[2]), network).run();
    }
}
