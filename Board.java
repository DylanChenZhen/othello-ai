package othelloai;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Rectangle;

/**
 * Models the 8x8 Othello board. The pieces are stored as a 2D array of ints
 * (WHITE, BLACK or EMPTY), and the board knows the rules for valid moves and
 * flipping. The board also draws itself with squares and piece images.
 * Computer players never try moves on this board: they ask it for a
 * Position, a compact copy with no graphics, and think with that instead.
 */
public class Board {

    private int[][] pieces;
    private int lastRow; // The square played most recently, or NO_SQUARE.
    private int lastCol;
    private Pane boardPane;
    private Rectangle[][] squares;
    private ImageView[][] pieceViews;
    private Image[] pieceImages; // Indexed by color.

    /**
     * Creates the visible board with its squares and the four starting pieces.
     * @param boardPane the pane to draw the board on
     */
    public Board(Pane boardPane) {
        this.boardPane = boardPane;
        this.pieces = new int[Constants.BOARD_SIZE][Constants.BOARD_SIZE];
        this.squares = new Rectangle[Constants.BOARD_SIZE][Constants.BOARD_SIZE];
        this.pieceViews = new ImageView[Constants.BOARD_SIZE][Constants.BOARD_SIZE];
        this.pieceImages = new Image[] {this.loadImage(Constants.WHITE),
                this.loadImage(Constants.BLACK)};
        this.setupGraphics();
        this.reset();
    }

    /**
     * Loads one player's piece picture, scaled down to the size of a piece.
     * @param color the color whose picture to load
     * @return the image for that color's pieces
     */
    private Image loadImage(int color) {
        return new Image(this.getClass().getResourceAsStream(Constants.PIECE_IMAGES[color]),
                Constants.PIECE_SIZE, Constants.PIECE_SIZE, true, true);
    }

    /**
     * Adds a square to the pane for every board space, with an empty image
     * view centered on top of it that will show the piece placed there.
     */
    private void setupGraphics() {
        int pieceOffset = (Constants.SQUARE_SIZE - Constants.PIECE_SIZE) / 2;
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                Rectangle square = new Rectangle(col * Constants.SQUARE_SIZE,
                        row * Constants.SQUARE_SIZE, Constants.SQUARE_SIZE,
                        Constants.SQUARE_SIZE);
                square.setFill(Constants.SQUARE_COLOR);
                square.setStroke(Constants.LINE_COLOR);
                this.squares[row][col] = square;

                ImageView pieceView = new ImageView();
                pieceView.setX(col * Constants.SQUARE_SIZE + pieceOffset);
                pieceView.setY(row * Constants.SQUARE_SIZE + pieceOffset);
                this.pieceViews[row][col] = pieceView;
            }
        }

        // Add all squares before any piece so pieces are always drawn on top.
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                this.boardPane.getChildren().add(this.squares[row][col]);
            }
        }
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                this.boardPane.getChildren().add(this.pieceViews[row][col]);
            }
        }
    }

    /**
     * Clears the board and places the four starting pieces in the middle.
     */
    public void reset() {
        this.lastRow = Constants.NO_SQUARE;
        this.lastCol = Constants.NO_SQUARE;
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                this.setPiece(row, col, Constants.EMPTY);
            }
        }
        int middle = Constants.BOARD_SIZE / 2;
        this.setPiece(middle - 1, middle - 1, Constants.BLACK);
        this.setPiece(middle, middle, Constants.BLACK);
        this.setPiece(middle - 1, middle, Constants.WHITE);
        this.setPiece(middle, middle - 1, Constants.WHITE);
        this.colorSquares();
    }

    /**
     * Changes what is on one square. Every change to the board goes through
     * this method, so the picture on screen always matches the array.
     * @param row the row of the square
     * @param col the column of the square
     * @param color WHITE, BLACK or EMPTY
     */
    private void setPiece(int row, int col, int color) {
        this.pieces[row][col] = color;
        if (color == Constants.EMPTY) {
            this.pieceViews[row][col].setImage(null);
        } else {
            this.pieceViews[row][col].setImage(this.pieceImages[color]);
        }
    }

    /**
     * Returns the color that plays against the given color.
     * @param color WHITE or BLACK
     * @return the other color
     */
    public int getOpponent(int color) {
        if (color == Constants.WHITE) {
            return Constants.BLACK;
        }
        return Constants.WHITE;
    }

    /**
     * Checks whether a row and column are on the board.
     * @param row the row to check
     * @param col the column to check
     * @return true if the square exists
     */
    private boolean isOnBoard(int row, int col) {
        return row >= 0 && row < Constants.BOARD_SIZE && col >= 0 && col < Constants.BOARD_SIZE;
    }

    /**
     * Counts the opponent pieces that would be sandwiched in one direction
     * if the given color played on the given square. It walks away from the
     * square over opponent pieces; they only count if the walk ends on one
     * of the player's own pieces.
     * @param row the row of the square being played
     * @param col the column of the square being played
     * @param rowStep how the row changes each step (-1, 0 or 1)
     * @param colStep how the column changes each step (-1, 0 or 1)
     * @param color the color being played
     * @return the number of pieces that would flip in this direction
     */
    private int countFlips(int row, int col, int rowStep, int colStep, int color) {
        int opponent = this.getOpponent(color);
        int count = 0;
        int currentRow = row + rowStep;
        int currentCol = col + colStep;
        while (this.isOnBoard(currentRow, currentCol)
                && this.pieces[currentRow][currentCol] == opponent) {
            count++;
            currentRow += rowStep;
            currentCol += colStep;
        }
        if (this.isOnBoard(currentRow, currentCol)
                && this.pieces[currentRow][currentCol] == color) {
            return count;
        }
        return 0;
    }

    /**
     * Checks whether a color may play on a square: the square must be empty
     * and the move must sandwich at least one opponent piece.
     * @param row the row of the square
     * @param col the column of the square
     * @param color the color that wants to play there
     * @return true if the move is allowed
     */
    public boolean isValidMove(int row, int col, int color) {
        if (!this.isOnBoard(row, col) || this.pieces[row][col] != Constants.EMPTY) {
            return false;
        }
        for (int rowStep = -1; rowStep <= 1; rowStep++) {
            for (int colStep = -1; colStep <= 1; colStep++) {
                if (this.countFlips(row, col, rowStep, colStep, color) > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks whether a color has any valid move anywhere on the board.
     * @param color the color to check
     * @return true if that color can move
     */
    public boolean hasValidMove(int color) {
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                if (this.isValidMove(row, col, color)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Places a piece and flips every sandwiched opponent piece in all eight
     * directions. The move should already have been checked with isValidMove.
     * The square is then highlighted, so a computer's move is easy to spot.
     * @param row the row of the square
     * @param col the column of the square
     * @param color the color of the piece being placed
     */
    public void makeMove(int row, int col, int color) {
        this.setPiece(row, col, color);
        for (int rowStep = -1; rowStep <= 1; rowStep++) {
            for (int colStep = -1; colStep <= 1; colStep++) {
                int flips = this.countFlips(row, col, rowStep, colStep, color);
                for (int i = 1; i <= flips; i++) {
                    this.setPiece(row + i * rowStep, col + i * colStep, color);
                }
            }
        }
        this.lastRow = row;
        this.lastCol = col;
        this.colorSquares();
    }

    /**
     * Gives every square its normal color, except the square that was
     * played most recently.
     */
    private void colorSquares() {
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                if (row == this.lastRow && col == this.lastCol) {
                    this.squares[row][col].setFill(Constants.LAST_MOVE_COLOR);
                } else {
                    this.squares[row][col].setFill(Constants.SQUARE_COLOR);
                }
            }
        }
    }

    /**
     * Copies the pieces into a Position for a computer player to think
     * about. The copy shares nothing with this board, so the engines can
     * safely use it on another thread while the window stays responsive.
     * @param color the color of the player about to move
     * @return the same pieces in the engines' compact form
     */
    public Position getPosition(int color) {
        long mine = 0;
        long theirs = 0;
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                long bit = 1L << (row * Constants.BOARD_SIZE + col);
                if (this.pieces[row][col] == color) {
                    mine |= bit;
                } else if (this.pieces[row][col] != Constants.EMPTY) {
                    theirs |= bit;
                }
            }
        }
        return new Position(mine, theirs, color);
    }

    /**
     * The game is over when neither player can move, which includes the
     * case where the board is full.
     * @return true if the game has ended
     */
    public boolean isGameOver() {
        return !this.hasValidMove(Constants.WHITE) && !this.hasValidMove(Constants.BLACK);
    }

    /**
     * Counts the pieces of one color, which is that player's score.
     * @param color the color to count
     * @return the number of pieces of that color on the board
     */
    public int countPieces(int color) {
        int count = 0;
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                if (this.pieces[row][col] == color) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Starts a human player's turn. Valid squares change color, and clicks
     * on the board are turned into a row and column and sent to the player.
     * @param player the human player to tell about clicks
     * @param color the color that player is placing
     */
    public void listen(HumanPlayer player, int color) {
        for (int row = 0; row < Constants.BOARD_SIZE; row++) {
            for (int col = 0; col < Constants.BOARD_SIZE; col++) {
                if (this.isValidMove(row, col, color)) {
                    this.squares[row][col].setFill(Constants.VALID_MOVE_COLOR);
                }
            }
        }
        this.boardPane.setOnMouseClicked((MouseEvent event) -> player.onSquareClicked(
                (int) (event.getY() / Constants.SQUARE_SIZE),
                (int) (event.getX() / Constants.SQUARE_SIZE)));
    }

    /**
     * Ends a human player's turn by ignoring clicks and removing the
     * valid-move colors, so nothing is highlighted on a computer's turn.
     */
    public void unlisten() {
        this.boardPane.setOnMouseClicked(null);
        this.colorSquares();
    }
}
