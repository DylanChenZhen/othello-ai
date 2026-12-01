package othelloai;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 * Starts JavaFX and sets up the Othello window. The PaneOrganizer builds
 * everything that appears inside it.
 */
public class App extends Application {

    /**
     * Builds the layout and shows the game window.
     * @param stage the application's main window
     */
    @Override
    public void start(Stage stage) {
        PaneOrganizer organizer = new PaneOrganizer();
        Scene scene = new Scene(organizer.getRoot());
        stage.setTitle("Othello");
        stage.setScene(scene);
        stage.setResizable(false);
        stage.show();
    }

    /*
    * Here is the mainline! No need to change this.
    */
    public static void main(String[] argv) {
        // launch is a method inherited from Application
        launch(argv);
    }
}
