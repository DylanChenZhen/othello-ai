package othelloai;

import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;

/**
 * Lays out the window: the board in the center and the controls menu on the
 * right. It also creates the game, which the controls menu tells what to do.
 */
public class PaneOrganizer {

    private BorderPane root;

    /**
     * Creates the board pane, the game that draws on it, and the controls.
     */
    public PaneOrganizer() {
        this.root = new BorderPane();

        Pane boardPane = new Pane();
        boardPane.setPrefSize(Constants.BOARD_WIDTH, Constants.BOARD_WIDTH);
        this.root.setCenter(boardPane);

        SetupGame game = new SetupGame(boardPane);
        Controls controls = new Controls(game);
        this.root.setRight(controls.getPane());
    }

    /**
     * Returns the root pane for the application scene.
     * @return the layout containing the board and the controls
     */
    public BorderPane getRoot() {
        return this.root;
    }
}
