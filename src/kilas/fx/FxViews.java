package kilas.fx;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.concurrent.Task;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;

final class FxViews {
    private FxViews() {}

    static <T extends Parent> T load(String file, Object controller) {
        var loader = new FXMLLoader(FxViews.class.getResource(file));
        loader.setController(controller);
        try {
            T view = loader.load();
            UIAnimator.buttons(view);
            return view;
        } catch (IOException error) {
            throw new UncheckedIOException("Gagal membuka " + file, error);
        }
    }

    static Image image(BufferedImage source) {
        return source == null ? null : SwingFXUtils.toFXImage(source, null);
    }

    static Button button(String name, Runnable action, String... classes) {
        Button button = new Button(name);
        button.getStyleClass().addAll(classes);
        button.setOnAction(event -> action.run());
        UIAnimator.applyHoverScale(button, 1.02);
        return button;
    }

    static StackPane preview(ImageView image) {
        StackPane canvas = new StackPane(image);
        canvas.getStyleClass().add("preview");
        canvas.setPadding(new Insets(12));
        canvas.setMinSize(0, 0);
        image.setPreserveRatio(true);
        image.setSmooth(true);
        image.fitWidthProperty().bind(javafx.beans.binding.Bindings.max(1, canvas.widthProperty().subtract(24)));
        image.fitHeightProperty().bind(javafx.beans.binding.Bindings.max(1, canvas.heightProperty().subtract(24)));
        return canvas;
    }

    static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        return label;
    }

    static ScrollPane scroll(javafx.scene.Node content) {
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    static void start(Task<?> work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        thread.start();
    }
}
