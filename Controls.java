package othelloai;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;

/*
 * Controls sets up the GUI for the game menu, allowing the user to pick the
 * game modes and to start and track games. Controls holds a one-way reference
 * to the Game, so it can control the Game's player settings.
 */
public class Controls {

  private SetupGame game;

  private VBox controlsPane;

  // Arrays for player buttons. Each button is checked to see if it is
  // selected when the user starts each game.
  private RadioButton[][] playerButtons;

  public Controls(SetupGame othello) {
    this.game = othello;

    this.controlsPane = new VBox();
    this.controlsPane.setPadding(new Insets(10));
    this.controlsPane.setSpacing(30);
    this.controlsPane.setAlignment(Pos.CENTER);

    this.setupInstructions();
    // The score and turn labels belong to the Referee, which keeps them updated.
    this.controlsPane.getChildren().add(this.game.getLabelPane());

    this.setupMenu();
    this.setupGameButtons();
  }

  /*
   * Returns the controls menu so the PaneOrganizer can add it to the root pane.
   */
  public Pane getPane() {
    return this.controlsPane;
  }

  private void setupInstructions() {
    Label instructionsLabel = new Label(
        "Select options, then press Apply Settings");
    this.controlsPane.getChildren().add(instructionsLabel);
  }

  /*
   * Sets up the two halves of the player mode menu.
   */
  private void setupMenu() {
    this.playerButtons = new RadioButton[2][Constants.MODE_NAMES.length];

    HBox playersMenu = new HBox();
    playersMenu.setSpacing(10);
    playersMenu.setAlignment(Pos.CENTER);
    playersMenu.getChildren().addAll(this.playerMenu(Constants.WHITE),
        this.playerMenu(Constants.BLACK));

    this.controlsPane.getChildren().add(playersMenu);
  }

  /*
   * Provides the menu for each player mode.
   */
  private VBox playerMenu(int player) {
    VBox playerMenu = new VBox();
    playerMenu.setPrefWidth(Constants.CONTROLS_PANE_WIDTH / 2);
    playerMenu.setSpacing(10);
    playerMenu.setAlignment(Pos.CENTER);

    // Player color.
    String playerColor = "White";
    if (player == Constants.BLACK) {
      playerColor = "Black";
    }
    Label playerName = new Label(playerColor);

    // Radio button group for player mode.
    ToggleGroup toggleGroup = new ToggleGroup();

    // One button per mode: a human, then each kind of computer player.
    for (int mode = 0; mode < Constants.MODE_NAMES.length; mode++) {
      RadioButton modeButton = new RadioButton(Constants.MODE_NAMES[mode]);
      modeButton.setToggleGroup(toggleGroup);
      modeButton.setFocusTraversable(false);
      this.playerButtons[player][mode] = modeButton;
    }
    this.playerButtons[player][Constants.HUMAN_MODE].setSelected(true);

    // Keep the buttons in a left-aligned column so their circles line up.
    VBox buttonColumn = new VBox();
    buttonColumn.setSpacing(10);
    buttonColumn.getChildren().addAll(this.playerButtons[player]);

    // Visually add the player mode menu.
    playerMenu.getChildren().addAll(playerName, buttonColumn);

    return playerMenu;
  }

  private void setupGameButtons() {
    Button applySettingsButton = new Button("Apply Settings");
    applySettingsButton.setOnAction((ActionEvent e)->this.applySettings(e));
    applySettingsButton.setFocusTraversable(false);

    Button resetButton = new Button("Reset");
    resetButton.setOnAction((ActionEvent e)-> this.resetHandler(e));
    resetButton.setFocusTraversable(false);

    Button quitButton = new Button("Quit");
    quitButton.setOnAction((ActionEvent e)->Platform.exit());
    quitButton.setFocusTraversable(false);

    this.controlsPane.getChildren().addAll(applySettingsButton, resetButton,
        quitButton);
  }

  /*
   * Handler for Apply Settings button.
   */

    public void applySettings(ActionEvent e) {

      // Determine game play mode for each player.
      int whitePlayerMode = 0;
      int blackPlayerMode = 0;
      for (int player = 0; player < 2; player++) {
        for (int mode = 0; mode < Constants.MODE_NAMES.length; mode++) {
          if (this.playerButtons[player][mode].isSelected()) {
            if (player == Constants.WHITE) {
              whitePlayerMode = mode;
            } else {
              blackPlayerMode = mode;
            }
          }
        }
      }

      // Setting the players starts the game, or continues it with new players.
      this.game.setPlayers(whitePlayerMode, blackPlayerMode);

  }

  /*
   * Handler for Reset button. Returns the game to its four starting pieces.
   */
    public void resetHandler(ActionEvent e) {
      this.game.reset();
    }
}
