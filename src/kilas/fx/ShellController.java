package kilas.fx;

import java.util.function.Consumer;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

final class ShellController {
    private final Consumer<String> open;
    @FXML private Label title;
    @FXML private VBox sidebar;
    @FXML private Button menu;
    @FXML private HBox footer;
    @FXML private StackPane body;
    @FXML Button back, next;

    ShellController(Consumer<String> open) {
        this.open = open;
    }

    @FXML private void initialize() {
        sidebar.managedProperty().bind(sidebar.visibleProperty());
        footer.managedProperty().bind(footer.visibleProperty());
        next.managedProperty().bind(next.visibleProperty());
        for (var node : sidebar.getChildren()) {
            Button item = (Button) node;
            var hint = new Tooltip();
            hint.textProperty().bind(item.textProperty());
            item.setTooltip(hint);
            item.accessibleTextProperty().bind(item.textProperty());
        }
        UIAnimator.fadeIn(sidebar, 180);
    }

    @FXML private void toggle() {
        boolean expanded = UIAnimator.toggleSidebar(sidebar, 208, 72);
        menu.setText(expanded ? "Ringkas menu" : "Buka menu");
        for (var node : sidebar.getChildren()) {
            ((Button) node).setContentDisplay(expanded ? ContentDisplay.LEFT : ContentDisplay.GRAPHIC_ONLY);
        }
    }

    @FXML private void navigate(ActionEvent event) {
        open.accept((String) ((Button) event.getSource()).getUserData());
    }

    void browse(String page) {
        sidebar.setVisible(true);
        footer.setVisible(false);
        for (var node : sidebar.getChildren()) {
            Button item = (Button) node;
            item.getStyleClass().remove("active");
            if (page.equals(item.getUserData())) {
                item.getStyleClass().add("active");
                title.setText(item.getText());
            }
        }
    }

    void session(String heading, boolean showNext) {
        sidebar.setVisible(false);
        footer.setVisible(true);
        next.setVisible(showNext);
        title.setText(heading);
    }

    void present(Parent page) {
        body.getChildren().setAll(page);
        UIAnimator.slideAndFadeIn(page, 9, 190);
    }
}
