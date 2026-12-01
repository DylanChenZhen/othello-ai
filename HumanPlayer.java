package othelloai;

/**
 * A player controlled by mouse clicks. On its turn it asks the board to
 * listen for clicks, and it keeps waiting until a valid square is clicked.
 */
public class HumanPlayer implements Player {

    private Referee referee;
    private Board board;
    private int color;

    /**
     * Stores what the player needs in order to move.
     * @param referee the referee to tell when the turn is over
     * @param board the board to place pieces on
     * @param color the color of this player's pieces
     */
    public HumanPlayer(Referee referee, Board board, int color) {
        this.referee = referee;
        this.board = board;
        this.color = color;
    }

    /**
     * Starts the turn by letting the board show the valid squares and send
     * clicks to this player.
     */
    @Override
    public void makeMove() {
        this.board.listen(this, this.color);
    }

    /**
     * Stops waiting for a click.
     */
    @Override
    public void cancelMove() {
        this.board.unlisten();
    }

    /**
     * Called by the board when a square is clicked. Clicks on invalid
     * squares are ignored, so the player can simply click again.
     * @param row the row of the clicked square
     * @param col the column of the clicked square
     */
    public void onSquareClicked(int row, int col) {
        if (this.board.isValidMove(row, col, this.color)) {
            // Stop listening first so extra clicks cannot make a second move.
            this.board.unlisten();
            this.board.makeMove(row, col, this.color);
            this.referee.turnOver();
        }
    }
}
