package othelloai;

import javafx.application.Platform;

/**
 * A player whose moves are picked by an Engine. The player itself knows
 * nothing about how moves are chosen; it only handles the turn.
 *
 * The stronger engines think for a second or more, and JavaFX cannot
 * redraw the window or respond to buttons while its own thread is busy.
 * So the thinking happens on a separate thread, and only the finished move
 * is handed back to the JavaFX thread to be placed on the board.
 */
public class ComputerPlayer implements Player {

    private Referee referee;
    private Board board;
    private int color;
    private Engine engine;
    private int turnNumber; // Counts turns started or cancelled.

    /**
     * Stores what the player needs in order to move.
     * @param referee the referee to tell when the turn is over
     * @param board the board to place pieces on
     * @param color the color of this player's pieces
     * @param engine what picks this player's moves
     */
    public ComputerPlayer(Referee referee, Board board, int color, Engine engine) {
        this.referee = referee;
        this.board = board;
        this.color = color;
        this.engine = engine;
    }

    /**
     * Starts thinking on a background thread. The referee only asks a
     * player to move when it has a valid move. The thread is a "daemon",
     * which means it never keeps the program alive after Quit is pressed.
     */
    @Override
    public void makeMove() {
        Position position = this.board.getPosition(this.color);
        this.turnNumber++;
        int turn = this.turnNumber;
        this.referee.showAnalysis(Constants.PLAYER_NAMES[this.color] + " is thinking...");
        Thread thread = new Thread(() -> {
            int square = this.engine.chooseMove(position);
            Platform.runLater(() -> this.finishMove(turn, square));
        });
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Runs on the JavaFX thread once the engine has chosen. If the turn was
     * cancelled while the engine was thinking, the turn number has moved on
     * and the late move is thrown away instead of landing on a new game.
     * @param turn the turn number the move was chosen for
     * @param square the chosen square, as row * 8 + col
     */
    private void finishMove(int turn, int square) {
        if (turn != this.turnNumber) {
            return;
        }
        this.board.makeMove(square / Constants.BOARD_SIZE, square % Constants.BOARD_SIZE,
                this.color);
        this.referee.showAnalysis(Constants.PLAYER_NAMES[this.color] + ":\n"
                + this.engine.getSummary());
        this.referee.turnOver();
    }

    /**
     * Tells the engine to stop and makes sure its answer will be ignored.
     */
    @Override
    public void cancelMove() {
        this.turnNumber++;
        this.engine.cancel();
    }
}
