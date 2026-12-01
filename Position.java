package othelloai;

/**
 * A compact, immutable snapshot of a game that the search engines think
 * with. Instead of an 8x8 array it stores two longs, where bit number
 * (row * 8 + col) says whether a square holds a piece. One long is for the
 * player about to move ("mine") and one is for the other player ("theirs"),
 * so the same code works for both colors. Finding moves and flipping pieces
 * become a handful of shifts, which is what lets the engines look at
 * hundreds of thousands of positions per second.
 *
 * The visible Board builds a Position when a computer player starts to
 * think; nothing here touches JavaFX.
 */
public class Position {

    // Masks that stop a shift from wrapping around the edge of the board.
    private static final long NOT_LEFT_COLUMN = 0xFEFEFEFEFEFEFEFEL;
    private static final long NOT_RIGHT_COLUMN = 0x7F7F7F7F7F7F7F7FL;
    private static final long INNER_COLUMNS = 0x7E7E7E7E7E7E7E7EL;

    private final long mine;
    private final long theirs;
    private final int mover; // The color (WHITE or BLACK) of the player to move.

    /**
     * Stores a position.
     * @param mine the squares of the player to move
     * @param theirs the squares of the other player
     * @param mover the color of the player to move
     */
    public Position(long mine, long theirs, int mover) {
        this.mine = mine;
        this.theirs = theirs;
        this.mover = mover;
    }

    /**
     * Returns the squares held by the player to move.
     * @return one bit per square
     */
    public long getMine() {
        return this.mine;
    }

    /**
     * Returns the squares held by the player who is not moving.
     * @return one bit per square
     */
    public long getTheirs() {
        return this.theirs;
    }

    /**
     * Returns the color of the player to move.
     * @return WHITE or BLACK
     */
    public int getMover() {
        return this.mover;
    }

    /**
     * Returns every square the player to move may play on.
     * @return one bit per valid square
     */
    public long getMoves() {
        return Position.findMoves(this.mine, this.theirs);
    }

    /**
     * Counts the squares that are still empty.
     * @return the number of empty squares
     */
    public int countEmpties() {
        return Constants.SQUARE_COUNT - Long.bitCount(this.mine | this.theirs);
    }

    /**
     * The game is over when neither player can move.
     * @return true if the game has ended
     */
    public boolean isGameOver() {
        return Position.findMoves(this.mine, this.theirs) == 0
                && Position.findMoves(this.theirs, this.mine) == 0;
    }

    /**
     * Returns the final score from the mover's point of view.
     * @return the mover's pieces minus the other player's pieces
     */
    public int getDiscDifference() {
        return Long.bitCount(this.mine) - Long.bitCount(this.theirs);
    }

    /**
     * Plays a square for the player to move and returns the position that
     * follows. Normally the other player moves next. If they have no valid
     * move they are skipped, so the same player moves again; the mover of
     * the new position is always whoever really plays next.
     * @param square the square to play, as row * 8 + col
     * @return the position after the move
     */
    public Position play(int square) {
        long flips = Position.findFlips(this.mine, this.theirs, square);
        long newMine = this.mine | flips | (1L << square);
        long newTheirs = this.theirs & ~flips;
        int opponent = Constants.WHITE + Constants.BLACK - this.mover;
        if (Position.findMoves(newTheirs, newMine) == 0
                && Position.findMoves(newMine, newTheirs) != 0) {
            return new Position(newMine, newTheirs, this.mover);
        }
        return new Position(newTheirs, newMine, opponent);
    }

    /**
     * Finds every square where a player may move. For each of the eight
     * directions it starts from the player's pieces, slides across
     * neighbouring opponent pieces, and marks the square just past them.
     * @param mine the squares of the player who wants to move
     * @param theirs the squares of the other player
     * @return one bit per valid square
     */
    public static long findMoves(long mine, long theirs) {
        long sideways = theirs & Position.INNER_COLUMNS;
        long moves = Position.slideUp(mine, sideways, 1)
                | Position.slideDown(mine, sideways, 1)
                | Position.slideUp(mine, theirs, Constants.BOARD_SIZE)
                | Position.slideDown(mine, theirs, Constants.BOARD_SIZE)
                | Position.slideUp(mine, sideways, Constants.BOARD_SIZE - 1)
                | Position.slideDown(mine, sideways, Constants.BOARD_SIZE - 1)
                | Position.slideUp(mine, sideways, Constants.BOARD_SIZE + 1)
                | Position.slideDown(mine, sideways, Constants.BOARD_SIZE + 1);
        return moves & ~(mine | theirs);
    }

    /**
     * Slides toward higher square numbers across opponent pieces.
     * @param mine the squares to start from
     * @param theirs the opponent squares that may be crossed
     * @param shift how far one step moves a bit
     * @return the squares one step past each run of opponent pieces
     */
    private static long slideUp(long mine, long theirs, int shift) {
        long run = theirs & (mine << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        return run << shift;
    }

    /**
     * Slides toward lower square numbers across opponent pieces.
     * @param mine the squares to start from
     * @param theirs the opponent squares that may be crossed
     * @param shift how far one step moves a bit
     * @return the squares one step past each run of opponent pieces
     */
    private static long slideDown(long mine, long theirs, int shift) {
        long run = theirs & (mine >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        return run >>> shift;
    }

    /**
     * Finds the opponent pieces that flip when a square is played.
     * @param mine the squares of the player moving
     * @param theirs the squares of the other player
     * @param square the square being played, as row * 8 + col
     * @return one bit per piece that flips (0 if the move is not valid)
     */
    public static long findFlips(long mine, long theirs, int square) {
        long start = 1L << square;
        long sideways = theirs & Position.INNER_COLUMNS;
        return Position.flipUp(start, mine, sideways, 1)
                | Position.flipDown(start, mine, sideways, 1)
                | Position.flipUp(start, mine, theirs, Constants.BOARD_SIZE)
                | Position.flipDown(start, mine, theirs, Constants.BOARD_SIZE)
                | Position.flipUp(start, mine, sideways, Constants.BOARD_SIZE - 1)
                | Position.flipDown(start, mine, sideways, Constants.BOARD_SIZE - 1)
                | Position.flipUp(start, mine, sideways, Constants.BOARD_SIZE + 1)
                | Position.flipDown(start, mine, sideways, Constants.BOARD_SIZE + 1);
    }

    /**
     * Collects the run of opponent pieces above a square in one direction.
     * The run only counts if it ends on one of the mover's own pieces.
     * @param start the square being played
     * @param mine the squares of the player moving
     * @param theirs the opponent squares that may be crossed
     * @param shift how far one step moves a bit
     * @return the pieces that flip in this direction
     */
    private static long flipUp(long start, long mine, long theirs, int shift) {
        long run = theirs & (start << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        run |= theirs & (run << shift);
        if ((mine & (run << shift)) != 0) {
            return run;
        }
        return 0;
    }

    /**
     * Collects the run of opponent pieces below a square in one direction.
     * The run only counts if it ends on one of the mover's own pieces.
     * @param start the square being played
     * @param mine the squares of the player moving
     * @param theirs the opponent squares that may be crossed
     * @param shift how far one step moves a bit
     * @return the pieces that flip in this direction
     */
    private static long flipDown(long start, long mine, long theirs, int shift) {
        long run = theirs & (start >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        run |= theirs & (run >>> shift);
        if ((mine & (run >>> shift)) != 0) {
            return run;
        }
        return 0;
    }

    /**
     * Returns the squares next to any of the given squares, in all eight
     * directions. The evaluators use this to find the edge of a group.
     * @param squares the squares to look around
     * @return every neighbouring square
     */
    public static long findNeighbors(long squares) {
        long sideways = ((squares << 1) & Position.NOT_LEFT_COLUMN)
                | ((squares >>> 1) & Position.NOT_RIGHT_COLUMN) | squares;
        return (sideways << Constants.BOARD_SIZE) | (sideways >>> Constants.BOARD_SIZE)
                | sideways;
    }
}
