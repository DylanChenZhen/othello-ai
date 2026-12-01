package othelloai;

import javafx.scene.paint.Color;

/**
 * Stores the values shared by the whole game: piece colors, board and piece
 * sizes, the delay between moves, the menu's player modes, and the settings
 * of the search engines, the neural network and its training.
 */
public class Constants {

    public static final int WHITE = 0;
    public static final int BLACK = 1;
    public static final int EMPTY = -1;
    public static final int CONTROLS_PANE_WIDTH = 300;

    public static final int BOARD_SIZE = 8; // Squares per row and per column.
    public static final int SQUARE_SIZE = 70;
    public static final int PIECE_SIZE = 60;
    public static final int BOARD_WIDTH = BOARD_SIZE * SQUARE_SIZE;
    public static final double MOVE_DELAY = 0.5; // Seconds before each player moves.

    public static final Color SQUARE_COLOR = Color.SEAGREEN;
    public static final Color VALID_MOVE_COLOR = Color.KHAKI;
    public static final Color LAST_MOVE_COLOR = Color.MEDIUMSEAGREEN;
    public static final Color LINE_COLOR = Color.BLACK;

    // Both arrays are indexed by piece color, so WHITE is Ben and BLACK is Tom.
    public static final String[] PLAYER_NAMES = {"Ben (White)", "Tom (Black)"};
    public static final String[] PIECE_IMAGES = {"ben_othello_piece.png",
            "tom_othello_piece.png"};

    // The menu's player modes: a human, the original MiniMax, then the three
    // tree-search engines. Each name's place in the array is its mode number.
    public static final int HUMAN_MODE = 0;
    public static final int MINIMAX_MODE = 1;
    public static final int ROLLOUT_MODE = 2;
    public static final int HEURISTIC_MODE = 3;
    public static final int NETWORK_MODE = 4;
    public static final String[] MODE_NAMES = {"Human", "MiniMax", "MCTS",
            "MCTS + strategy", "AlphaZero"};
    public static final long THINK_MILLIS = 1500; // Longest a computer thinks.
    public static final int LABEL_SPACING = 10;
    public static final int ANALYSIS_LABEL_HEIGHT = 40;
    public static final int NO_SQUARE = -1; // Row and column of a move with no square.

    // Value of a finished game to its winner, larger than any sum of weights.
    public static final int WIN_VALUE = 100000;
    public static final int MINIMAX_DEPTH = 3; // The original AI's top level.

    // Corners are the best squares and the squares next to them are the worst.
    public static final int[][] BOARD_WEIGHTS = {
            {200, -70, 30, 25, 25, 30, -70, 200},
            {-70, -100, -10, -10, -10, -10, -100, -70},
            {30, -10, 2, 2, 2, 2, -10, 30},
            {25, -10, 2, 2, 2, 2, -10, 25},
            {25, -10, 2, 2, 2, 2, -10, 25},
            {30, -10, 2, 2, 2, 2, -10, 30},
            {-70, -100, -10, -10, -10, -10, -100, -70},
            {200, -70, 30, 25, 25, 30, -70, 200}};

    // ----- Search engines -----

    public static final int SQUARE_COUNT = BOARD_SIZE * BOARD_SIZE;
    public static final int MAX_MOVES = 34; // No position has more valid moves.
    public static final long NANOS_PER_MILLI = 1000000L;

    // Monte Carlo tree search.
    public static final double EXPLORATION = 1.5;
    public static final double ROLLOUT_EXPLORATION = 6.0;
    public static final double UNVISITED_PENALTY = 0.2;
    public static final int CLOCK_CHECK_INTERVAL = 8; // Simulations between clock checks.
    public static final int MAX_SEARCH_THREADS = 8; // For the network's batched search.
    public static final long HELPER_IDLE_SECONDS = 10;
    public static final int MAX_SIMULATIONS = 400000; // Keeps the tree's memory bounded.
    // A win is worth at least this much; the rest is a bonus for the margin.
    public static final double WIN_BASE_VALUE = 0.9;
    public static final double NOISE_SHAPE = 0.5;
    public static final double NOISE_WEIGHT = 0.25;

    // Endgame solver.
    public static final int ROOT_SOLVE_EMPTIES = 14; // Try to play perfectly from here.
    public static final long ROOT_SOLVE_NODE_LIMIT = 20000000L;
    public static final int LEAF_SOLVE_EMPTIES = 6; // Solve tree positions this late.
    public static final int SORT_MIN_EMPTIES = 4;
    public static final int CORNER_SORT_BONUS = 3;

    // Heuristic evaluator: how much each strategic feature is worth.
    public static final double MOBILITY_WEIGHT = 12;
    public static final double FRONTIER_WEIGHT = 4.5;
    public static final double CORNER_WEIGHT = 30;
    public static final double X_SQUARE_WEIGHT = 20;
    public static final double C_SQUARE_WEIGHT = 7;
    public static final double ANCHORED_WEIGHT = 6;
    public static final double PIECE_WEIGHT = 0.15;
    public static final int PIECE_COUNT_EMPTIES = 20;
    public static final double HEURISTIC_SCALE = 120; // Score that means "clearly winning".
    public static final double PRIOR_REPLY_WEIGHT = 0.35;
    public static final double PRIOR_PASS_BONUS = 2;
    public static final double PRIOR_CORNER_BONUS = 3;
    public static final double PRIOR_X_PENALTY = 2;
    public static final double PRIOR_C_PENALTY = 1;
    public static final double PRIOR_EDGE_BONUS = 0.4;

    // Neural network.
    public static final int PADDED_SQUARES = (BOARD_SIZE + 2) * (BOARD_SIZE + 2);
    public static final int INPUT_PLANES = 3;
    public static final int POLICY_PLANES = 2;
    public static final int VALUE_HIDDEN = 64;
    public static final int NETWORK_CHANNELS = 32;
    public static final int NETWORK_BLOCKS = 2;
    public static final double SMALL_INIT = 0.3;
    public static final double VALUE_LOSS_WEIGHT = 1.0;
    public static final double TINY = 1e-12;
    public static final String NETWORK_FILE = "network.weights";

    // Self-play training.
    public static final int SYMMETRY_COUNT = 8;
    public static final int TEACHER_SIMULATIONS = 8000;
    public static final int SELF_PLAY_SIMULATIONS = 200;
    public static final int SELF_PLAY_SOLVE_EMPTIES = 10;
    public static final int RANDOM_MOVE_PLIES = 12; // Early moves picked by chance.
    public static final int MAX_EXAMPLES = 400000;
    public static final int BATCH_SIZE = 256;
    public static final double LEARNING_RATE = 0.002;
    public static final double FINAL_RATE_FRACTION = 0.1;
    public static final int TEACHER_CHUNKS = 10;
    public static final double WEIGHT_DECAY = 0.0001;
    public static final double ADAM_AVERAGE_DECAY = 0.9;
    public static final double ADAM_SQUARE_DECAY = 0.999;
    public static final double ADAM_EPSILON = 1e-8;
    public static final int CHECK_SIMULATIONS = 400;
    public static final int CHECK_GAMES = 40;

    // Arena matches.
    public static final long ARENA_MAX_MILLIS = 60000;
    public static final int ARENA_OPENING_PLIES = 6;
    public static final long ARENA_SEED = 15;
    public static final int SPARE_PROCESSORS = 2; // Left free for the rest of the computer.

    public static final long RANDOM_MULTIPLIER = 0x9E3779B97F4A7C15L;
}
