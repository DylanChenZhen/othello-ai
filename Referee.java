package othelloai;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;

/**
 * Runs the turn-taking. The referee tells one player at a time to move and
 * waits to be told the turn is over. It also keeps the score and turn labels
 * up to date and announces the winner. A Timeline adds a short pause before
 * every move so each move can be seen, even when two computers are playing.
 * A third label shows what the computer players report about their thinking.
 */
public class Referee {

    private Board board;
    private Player[] players; // Indexed by color; null until settings are applied.
    private int currentColor;
    private Timeline timeline;
    private Label scoreLabel;
    private Label turnLabel;
    private Label analysisLabel;
    private VBox labelPane;

    /**
     * Sets up the labels and the timeline, then waits for players.
     * @param board the board the game is played on
     */
    public Referee(Board board) {
        this.board = board;
        this.scoreLabel = new Label();
        this.turnLabel = new Label();
        this.analysisLabel = new Label();
        this.analysisLabel.setTextAlignment(TextAlignment.CENTER);
        // Room for two lines, so the menu does not jump when the text changes.
        this.analysisLabel.setMinHeight(Constants.ANALYSIS_LABEL_HEIGHT);
        this.labelPane = new VBox(Constants.LABEL_SPACING, this.scoreLabel, this.turnLabel,
                this.analysisLabel);
        this.labelPane.setAlignment(Pos.CENTER);

        this.timeline = new Timeline(new KeyFrame(Duration.seconds(Constants.MOVE_DELAY),
                (ActionEvent event) -> this.startTurn()));
        this.timeline.setCycleCount(Timeline.INDEFINITE);
        this.reset();
    }

    /**
     * Called by the timeline after the pause. The timeline is stopped first
     * because a turn can take any amount of time; it is only played again
     * once the player has finished moving.
     */
    private void startTurn() {
        this.timeline.stop();
        this.players[this.currentColor].makeMove();
    }

    /**
     * Called by a player after it places a piece. Updates the labels, then
     * either ends the game or decides who moves next. A player with no valid
     * move is skipped, so the same player goes again.
     */
    public void turnOver() {
        int opponent = this.board.getOpponent(this.currentColor);
        this.updateScore();
        if (this.board.isGameOver()) {
            this.announceWinner();
        } else {
            if (this.board.hasValidMove(opponent)) {
                this.currentColor = opponent;
                this.turnLabel.setText("Turn: " + Constants.PLAYER_NAMES[opponent]);
            } else {
                this.turnLabel.setText(Constants.PLAYER_NAMES[opponent] + " has no moves.\n"
                        + "Turn: " + Constants.PLAYER_NAMES[this.currentColor]);
            }
            this.timeline.play();
        }
    }

    /**
     * Swaps in new players and carries on from the current board, so this
     * both starts a new game and changes the players in the middle of one.
     * @param whitePlayer the player placing white pieces
     * @param blackPlayer the player placing black pieces
     */
    public void setPlayers(Player whitePlayer, Player blackPlayer) {
        this.timeline.stop();
        this.cancelTurn();
        this.players = new Player[] {whitePlayer, blackPlayer};
        if (!this.board.isGameOver()) {
            this.turnLabel.setText("Turn: " + Constants.PLAYER_NAMES[this.currentColor]);
            this.timeline.play();
        }
    }

    /**
     * Stops the game and puts the board and labels back to the start. The
     * game begins again when Apply Settings is pressed.
     */
    public void reset() {
        this.timeline.stop();
        this.cancelTurn();
        this.board.reset();
        this.players = null;
        this.currentColor = Constants.WHITE;
        this.updateScore();
        this.turnLabel.setText("Press Apply Settings to start");
    }

    /**
     * Cancels the current player's turn in case it had already started: a
     * human may be waiting to click, and a computer may still be thinking.
     */
    private void cancelTurn() {
        if (this.players != null) {
            this.players[this.currentColor].cancelMove();
        }
        this.analysisLabel.setText("");
    }

    /**
     * Shows what a computer player is doing or what its search found.
     * @param text a short message for the analysis label
     */
    public void showAnalysis(String text) {
        this.analysisLabel.setText(text);
    }

    /**
     * Shows how many pieces each player has on the board.
     */
    private void updateScore() {
        this.scoreLabel.setText(
                Constants.PLAYER_NAMES[Constants.WHITE] + ": "
                + this.board.countPieces(Constants.WHITE) + "\n"
                + Constants.PLAYER_NAMES[Constants.BLACK] + ": "
                + this.board.countPieces(Constants.BLACK));
    }

    /**
     * Shows who won, which is whoever has more pieces once nobody can move.
     */
    private void announceWinner() {
        int whiteCount = this.board.countPieces(Constants.WHITE);
        int blackCount = this.board.countPieces(Constants.BLACK);
        if (whiteCount > blackCount) {
            this.turnLabel.setText("Game over: " + Constants.PLAYER_NAMES[Constants.WHITE]
                    + " wins!");
        } else if (blackCount > whiteCount) {
            this.turnLabel.setText("Game over: " + Constants.PLAYER_NAMES[Constants.BLACK]
                    + " wins!");
        } else {
            this.turnLabel.setText("Game over: it's a tie!");
        }
    }

    /**
     * Returns the score, turn and analysis labels so they can be added to
     * the menu.
     * @return the pane holding the labels
     */
    public Pane getLabelPane() {
        return this.labelPane;
    }
}
