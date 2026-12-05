package kilas.fx;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Dialog;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Region;
import javafx.util.Duration;

public final class UIAnimator {
    private static final boolean REDUCED = Boolean.getBoolean("memora.reduceMotion");
    private static final Interpolator EASE = Interpolator.EASE_OUT;
    private static final Object SCALE = new Object(), ENTER = new Object(), WIDTH = new Object(), EXPANDED = new Object();

    private UIAnimator() {}

    public static void fadeIn(Node node, double durationMs) {
        slideAndFadeIn(node, 0, durationMs);
    }

    public static void slideAndFadeIn(Node node, double offsetY, double durationMs) {
        if (REDUCED) {
            node.setOpacity(1);
            node.setTranslateY(0);
            return;
        }
        Timeline motion = timeline(node, ENTER);
        motion.stop();
        node.setOpacity(0);
        node.setTranslateY(offsetY);
        motion.getKeyFrames().setAll(new KeyFrame(Duration.millis(durationMs),
            new KeyValue(node.opacityProperty(), 1, EASE),
            new KeyValue(node.translateYProperty(), 0, EASE)));
        motion.playFromStart();
    }

    public static void applyHoverScale(Node button, double targetScale) {
        if (REDUCED || button.getProperties().containsKey(SCALE)) return;
        Timeline motion = timeline(button, SCALE);
        javafx.beans.InvalidationListener update = ignored -> {
            boolean pressed = button instanceof ButtonBase action ? action.isArmed() : button.isPressed();
            double scale = button.isDisabled() ? 1 : pressed ? 0.97 : button.isHover() ? targetScale : 1;
            double current = button.getScaleX();
            motion.stop();
            button.setScaleX(current);
            button.setScaleY(current);
            motion.getKeyFrames().setAll(new KeyFrame(Duration.millis(150),
                new KeyValue(button.scaleXProperty(), scale, EASE),
                new KeyValue(button.scaleYProperty(), scale, EASE)));
            motion.playFromStart();
        };
        button.hoverProperty().addListener(update);
        if (button instanceof ButtonBase action) action.armedProperty().addListener(update);
        else button.pressedProperty().addListener(update);
        button.disabledProperty().addListener(update);
    }

    public static boolean toggleSidebar(Region sidebar, double expandedWidth, double collapsedWidth) {
        Timeline motion = timeline(sidebar, WIDTH);
        // Reverse the intended destination even if the last click is still animating.
        boolean expand = !(boolean) sidebar.getProperties().getOrDefault(EXPANDED, sidebar.getPrefWidth() == expandedWidth);
        sidebar.getProperties().put(EXPANDED, expand);
        double width = expand ? expandedWidth : collapsedWidth;
        double current = sidebar.getPrefWidth();
        motion.stop();
        if (REDUCED) sidebar.setPrefWidth(width);
        else {
            sidebar.setPrefWidth(current);
            motion.getKeyFrames().setAll(new KeyFrame(Duration.millis(190),
                new KeyValue(sidebar.prefWidthProperty(), width, EASE)));
            motion.playFromStart();
        }
        return expand;
    }

    private static Timeline timeline(Node node, Object key) {
        return (Timeline) node.getProperties().computeIfAbsent(key, ignored -> new Timeline());
    }

    static void buttons(Node node) {
        if (node instanceof ButtonBase) applyHoverScale(node, 1.02);
        else if (node instanceof ScrollPane scroll) buttons(scroll.getContent());
        else if (node instanceof Parent parent) parent.getChildrenUnmodifiable().forEach(UIAnimator::buttons);
    }

    static void animateDialog(Dialog<?> dialog) {
        var pane = dialog.getDialogPane();
        String css = UIAnimator.class.getResource("memora.css").toExternalForm();
        if (!pane.getStylesheets().contains(css)) pane.getStylesheets().add(css);
        dialog.setOnShown(event -> {
            buttons(pane);
            slideAndFadeIn(pane, 6, 180);
        });
    }
}
