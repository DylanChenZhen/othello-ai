package othelloai;

/**
 * Something that can pick a move for the player whose turn it is. The
 * ComputerPlayer only talks to its brain through this interface, so the
 * same player class works with the original MiniMax, with Monte Carlo
 * tree search, and with the AlphaZero-style neural network search.
 */
public interface Engine {

    /**
     * Picks a move. The player to move always has at least one valid move.
     * @param position the position to think about
     * @return the chosen square, as row * 8 + col
     */
    int chooseMove(Position position);

    /**
     * Asks an engine that is still thinking to stop as soon as it can.
     */
    void cancel();

    /**
     * Describes the last search in a few words, for the analysis label.
     * @return a short summary of what the engine found
     */
    String getSummary();
}
