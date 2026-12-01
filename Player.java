package othelloai;

/**
 * Something that can take a turn in Othello. The referee only talks to
 * players through this interface, so it never needs to know whether a
 * player is a human or a computer.
 */
public interface Player {

    /**
     * Starts this player's turn. When the player has placed a piece, it
     * must tell the referee that its turn is over.
     */
    void makeMove();

    /**
     * Abandons a turn that has started but not finished, because the game
     * was reset or the players were changed. A player that is waiting for
     * a click or still thinking must not place a piece afterwards.
     */
    void cancelMove();
}
