package othelloai;

import javafx.scene.layout.Pane;

/**
 * The top-level logic class. It creates the board and the referee, and gives
 * the Controls simple methods for choosing the players and resetting the game.
 */
public class SetupGame {

    private Board board;
    private Referee referee;
    private NeuralNetwork network; // Null if the weights file is missing.

    /**
     * Creates the visible board and the referee that runs the turns on it.
     * @param boardPane the pane the board is drawn on
     */
    public SetupGame(Pane boardPane) {
        this.board = new Board(boardPane);
        this.referee = new Referee(this.board);
        this.network = NeuralNetwork.loadShipped();
    }

    /**
     * Creates both players from the modes picked in the menu and hands them
     * to the referee, which starts (or continues) the game with them.
     * @param whiteMode a mode number from Constants, such as HUMAN_MODE
     * @param blackMode a mode number from Constants, such as HUMAN_MODE
     */
    public void setPlayers(int whiteMode, int blackMode) {
        Player whitePlayer = this.createPlayer(whiteMode, Constants.WHITE);
        Player blackPlayer = this.createPlayer(blackMode, Constants.BLACK);
        this.referee.setPlayers(whitePlayer, blackPlayer);
    }

    /**
     * Makes one player. This is the only place that knows whether a player
     * is a human or a computer; everything else just uses the Player interface.
     * @param mode a mode number from Constants, such as HUMAN_MODE
     * @param color the color of the pieces this player places
     * @return the new player
     */
    private Player createPlayer(int mode, int color) {
        if (mode == Constants.HUMAN_MODE) {
            return new HumanPlayer(this.referee, this.board, color);
        }
        return new ComputerPlayer(this.referee, this.board, color, this.createEngine(mode));
    }

    /**
     * Makes the brain for a computer player. The three tree-search engines
     * are the same MonteCarloSearch; they differ only in the Evaluator that
     * judges positions for it.
     * @param mode a computer mode number from Constants
     * @return the engine for that mode
     */
    private Engine createEngine(int mode) {
        if (mode == Constants.MINIMAX_MODE) {
            return new MinimaxEngine(Constants.MINIMAX_DEPTH);
        } else if (mode == Constants.ROLLOUT_MODE) {
            return new MonteCarloSearch(new RolloutEvaluator(System.nanoTime()),
                    Constants.ROLLOUT_EXPLORATION, Constants.MAX_SIMULATIONS,
                    Constants.THINK_MILLIS);
        } else if (mode == Constants.NETWORK_MODE && this.network != null) {
            // The network is slow to run, so it gets several threads.
            return new MonteCarloSearch(NetworkEvaluator.createGroup(this.network),
                    Constants.EXPLORATION, Constants.MAX_SIMULATIONS,
                    Constants.THINK_MILLIS);
        }
        // Without its weights file, AlphaZero falls back to this engine.
        return new MonteCarloSearch(new HeuristicEvaluator(), Constants.EXPLORATION,
                Constants.MAX_SIMULATIONS, Constants.THINK_MILLIS);
    }

    /**
     * Puts the game back to the four starting pieces.
     */
    public void reset() {
        this.referee.reset();
    }

    /**
     * Returns the referee's labels so the Controls can display them.
     * @return the pane holding the referee's labels
     */
    public Pane getLabelPane() {
        return this.referee.getLabelPane();
    }
}
