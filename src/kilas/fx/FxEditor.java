package kilas.fx;

import java.awt.Dimension;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.concurrent.Task;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.Duration;
import javax.imageio.ImageIO;
import kilas.capture.PhotoSession.Shot;
import kilas.edit.CustomFrame;
import kilas.edit.PhotoSheet;
import kilas.edit.PhotoSheet.Filter;
import kilas.edit.PhotoSheet.Placement;
import kilas.edit.PhotoSheet.Theme;
import kilas.edit.SessionEdit;

final class FxEditor {
    private static final int GIF_FRAMES = 50;
    private static final int GIF_FRAME_INTERVAL = 40;

    private final SessionEdit edit;
    private final int step;
    private final BorderPane page;
    private final Preview preview = new Preview();
    private final Timeline playback = new Timeline();
    @FXML private ScrollPane tools;
    @FXML private VBox themes;
    @FXML private Label frameInfo, frameName, frameHint, frameNumber;
    @FXML private Button importButton, play;
    @FXML private ComboBox<Integer> slots;
    @FXML private ComboBox<Filter> filters;
    @FXML private ComboBox<Double> speed;
    @FXML private Slider x, y, zoom, angle;
    @FXML private Label xLabel, yLabel, zoomLabel, angleLabel;
    @FXML private CheckBox flipX, flipY;
    private final List<BufferedImage> stills;
    private boolean stopped;
    private boolean loading;
    private int slot;
    private int frame;

    FxEditor(SessionEdit edit, int step) {
        this.edit = edit;
        this.step = step;
        stills = edit.shots().stream().map(Shot::still).toList();

        page = FxViews.load("Editor.fxml", this);
        page.setCenter(preview);
        tools.prefWidthProperty().bind(page.widthProperty().multiply(0.32));

        switch (step) {
            case 1 -> frames();
            case 2 -> layout();
            case 3 -> filters();
            case 4 -> video();
            case 5 -> timelapse();
            default -> throw new IllegalArgumentException("Tahap editor tidak dikenal.");
        }
    }

    Parent view() {
        return page;
    }

    void stop() {
        stopped = true;
        playback.stop();
    }

    private void frames() {
        tools.setContent(FxViews.load("EditorFrames.fxml", this));
        frameInfo.setText(edit.layout.toString());
        frameHint.setText("Gunakan PNG dengan " + edit.layout.count + " area foto transparan yang terpisah.");
        for (Theme theme : Theme.values()) {
            ImageView thumbnail = new ImageView(FxViews.image(
                PhotoSheet.render(stills, edit.layout, theme, edit.placements(), edit.filters(), 140)));
            thumbnail.setPreserveRatio(true);
            thumbnail.setFitWidth(70);
            thumbnail.setFitHeight(70);
            Button option = FxViews.button(theme.toString(), () -> {
                edit.useTheme(theme);
                updateFrame();
            }, "theme-choice");
            option.setGraphic(thumbnail);
            option.setUserData(theme);
            themes.getChildren().add(option);
        }
        updateFrame();
    }

    private void updateFrame() {
        frameName.setText("Aktif: " + edit.frameName());
        frameName.setTooltip(new Tooltip(edit.frameName()));
        themes.getChildren().forEach(option -> option.pseudoClassStateChanged(
            PseudoClass.getPseudoClass("selected"), option.getUserData() == edit.theme));
        renderPhoto(false);
    }

    @FXML private void chooseFrame() {
        File file = pngChooser("Impor bingkai buatan sendiri").showOpenDialog(window());
        if (file == null) return;
        Task<CustomFrame> read = new Task<>() {
            @Override
            protected CustomFrame call() throws IOException {
                return CustomFrame.read(file.toPath(), edit.layout.count);
            }
        };
        importButton.setDisable(true);
        importButton.setText("Membaca PNG…");
        read.setOnSucceeded(event -> {
            finishImport();
            if (stopped) return;
            edit.useCustomFrame(read.getValue());
            updateFrame();
        });
        read.setOnFailed(event -> {
            finishImport();
            if (!stopped) warn("Bingkai belum bisa dibuka", read.getException().getMessage());
        });
        FxViews.start(read, "memora-editor-png");
    }

    private void finishImport() {
        importButton.setText("Impor PNG");
        importButton.setDisable(false);
    }

    @FXML private void saveTemplate() {
        FileChooser chooser = pngChooser("Simpan template bingkai");
        chooser.setInitialFileName("memora-template-" + edit.layout.count + "-foto.png");
        File selected = chooser.showSaveDialog(window());
        if (selected == null) return;
        Path file = selected.toPath();
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
            file = file.resolveSibling(file.getFileName() + ".png");
        }
        try {
            writeTemplate(file);
        } catch (FileAlreadyExistsException error) {
            warn("File sudah ada", "Pilih nama baru untuk template.");
        } catch (IOException error) {
            warn("Template belum bisa disimpan", error.getMessage());
        }
    }

    private void writeTemplate(Path file) throws IOException {
        BufferedImage template = PhotoSheet.template(edit.layout);
        var output = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW);
        try (output) {
            if (!ImageIO.write(template, "PNG", output)) {
                throw new IOException("Penyandi PNG tidak tersedia.");
            }
        } catch (IOException error) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
    }

    private void layout() {
        tools.setContent(FxViews.load("EditorLayout.fxml", this));
        xLabel.textProperty().bind(x.valueProperty().asString("Geser horizontal  %.0f%%"));
        yLabel.textProperty().bind(y.valueProperty().asString("Geser vertikal  %.0f%%"));
        zoomLabel.textProperty().bind(zoom.valueProperty().asString("Zoom  %.0f%%"));
        angleLabel.textProperty().bind(angle.valueProperty().asString("Putar  %.0f°"));
        for (Slider slider : List.of(x, y, zoom, angle)) {
            slider.valueProperty().addListener((obs, old, changed) -> updatePlacement());
        }
        useSlots(this::loadPlacement);
        loadPlacement();
    }

    private void loadPlacement() {
        loading = true;
        Placement placement = edit.placement(slot);
        x.setValue(placement.x());
        y.setValue(placement.y());
        zoom.setValue(placement.zoom());
        angle.setValue(placement.angle());
        flipX.setSelected(placement.flipX());
        flipY.setSelected(placement.flipY());
        loading = false;
        renderPhoto(true);
    }

    @FXML private void updatePlacement() {
        if (loading) return;
        edit.place(slot, new Placement(value(x), value(y), value(zoom), value(angle),
            flipX.isSelected(), flipY.isSelected()));
        renderPhoto(true);
    }

    @FXML private void resetPlacement() {
        edit.place(slot, PhotoSheet.DEFAULT);
        loadPlacement();
    }

    private void filters() {
        tools.setContent(FxViews.load("EditorFilters.fxml", this));
        filters.getItems().setAll(Filter.values());
        filters.setValue(edit.filter(slot));
        useSlots(() -> {
            filters.setValue(edit.filter(slot));
            renderPhoto(true);
        });
        filters.setOnAction(event -> {
            edit.filter(slot, filters.getValue());
            renderPhoto(true);
        });
        renderPhoto(true);
    }

    @FXML private void applyToAll() {
        edit.filterAll(filters.getValue());
        renderPhoto(true);
    }

    private void video() {
        tools.setContent(FxViews.load("EditorVideo.fxml", this));
        filters.getItems().setAll(Filter.values());
        filters.setValue(edit.videoFilter);
        filters.setOnAction(event -> {
            edit.videoFilter = filters.getValue();
            renderMotion();
        });
        configureTimeline(GIF_FRAME_INTERVAL);
        renderMotion();
    }

    private void timelapse() {
        tools.setContent(FxViews.load("EditorTimelapse.fxml", this));
        speed.getItems().setAll(0.5, 1.0, 2.0);
        speed.setValue(edit.timelapseSpeed);
        speed.setOnAction(event -> {
            edit.timelapseSpeed = speed.getValue();
            configureTimeline(edit.holdMillis());
        });
        configureTimeline(edit.holdMillis());
        renderTimelapse();
    }

    private void configureTimeline(int delayMillis) {
        boolean playing = playback.getStatus() == Animation.Status.RUNNING;
        playback.stop();
        playback.getKeyFrames().setAll(new KeyFrame(Duration.millis(delayMillis), event -> advance(1)));
        playback.setCycleCount(Animation.INDEFINITE);
        if (playing) playback.playFromStart();
    }

    @FXML private void togglePlayback() {
        if (playback.getStatus() == Animation.Status.RUNNING) {
            playback.stop();
            play.setText(step == 4 ? "Putar GIF" : "Putar");
        } else {
            playback.playFromStart();
            play.setText("Jeda");
        }
    }

    @FXML private void previousFrame() { stepFrame(-1); }
    @FXML private void nextFrame() { stepFrame(1); }

    private void stepFrame(int direction) {
        playback.stop();
        play.setText("Putar");
        advance(direction);
    }

    private void advance(int direction) {
        if (step == 4) {
            frame = Math.floorMod(frame + direction, GIF_FRAMES);
            renderMotion();
        } else {
            frame = Math.floorMod(frame + direction, edit.shots().size());
            renderTimelapse();
        }
    }

    private void renderPhoto(boolean selected) {
        preview.show(edit.render(stills, edit.filters(), 900), selected ? edit.slotBounds(slot) : null);
    }

    private void renderMotion() {
        double offset = frame / (double) (GIF_FRAMES - 1);
        List<BufferedImage> sequence = edit.shots().stream().map(shot -> shot.atFraction(offset)).toList();
        preview.show(edit.render(sequence, Collections.nCopies(sequence.size(), edit.videoFilter), 480), null);
    }

    private void renderTimelapse() {
        Dimension size = edit.timelapseSize(640);
        preview.show(PhotoSheet.single(stills.get(frame), edit.placement(frame), edit.filter(frame),
            size.width, size.height), null);
        frameNumber.setText("Frame " + (frame + 1) + " / " + stills.size());
    }

    private void useSlots(Runnable load) {
        slots.getItems().setAll(IntStream.rangeClosed(1, stills.size()).boxed().toList());
        slots.setValue(slot + 1);
        slots.setOnAction(event -> {
            slot = slots.getValue() - 1;
            load.run();
        });
        preview.onSlot(index -> slots.setValue(index + 1));
        preview.image.getStyleClass().add("selectable-photo");
    }

    private Window window() {
        return page.getScene() == null ? null : page.getScene().getWindow();
    }

    private void warn(String title, String message) {
        Alert error = new Alert(Alert.AlertType.WARNING);
        if (window() != null) error.initOwner(window());
        error.setTitle(title);
        error.setHeaderText(null);
        error.setContentText(message);
        UIAnimator.animateDialog(error);
        error.showAndWait();
    }

    private static FileChooser pngChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Bingkai PNG", "*.png"));
        return chooser;
    }

    private static int value(Slider slider) {
        return (int) Math.round(slider.getValue());
    }

    private final class Preview extends Pane {
        private final ImageView image = new ImageView();
        private final Rectangle outline = new Rectangle();
        private Rectangle2D.Double selection;

        Preview() {
            getStyleClass().addAll("editor-preview", "preview");
            setMinSize(220, 180);
            image.setManaged(false);
            image.setPreserveRatio(true);
            image.setSmooth(true);
            outline.setManaged(false);
            outline.setMouseTransparent(true);
            outline.getStyleClass().add("slot-outline");
            outline.setVisible(false);
            getChildren().addAll(image, outline);
        }

        void show(BufferedImage next, Rectangle2D.Double selected) {
            image.setImage(FxViews.image(next));
            selection = selected;
            requestLayout();
        }

        void onSlot(IntConsumer action) {
            image.setOnMouseClicked(event -> {
                var bounds = image.getBoundsInLocal();
                if (bounds.getWidth() <= 0 || bounds.getHeight() <= 0) return;
                int selected = edit.slotAt((event.getX() - bounds.getMinX()) / bounds.getWidth(),
                    (event.getY() - bounds.getMinY()) / bounds.getHeight());
                if (selected >= 0) action.accept(selected);
            });
        }

        @Override
        protected void layoutChildren() {
            image.setFitWidth(Math.max(1, getWidth() - 30));
            image.setFitHeight(Math.max(1, getHeight() - 30));
            var bounds = image.getBoundsInLocal();
            image.relocate((getWidth() - bounds.getWidth()) / 2, (getHeight() - bounds.getHeight()) / 2);
            outline.setVisible(selection != null);
            if (selection != null) {
                var display = image.getBoundsInParent();
                outline.setX(display.getMinX() + selection.x * display.getWidth());
                outline.setY(display.getMinY() + selection.y * display.getHeight());
                outline.setWidth(selection.width * display.getWidth());
                outline.setHeight(selection.height * display.getHeight());
            }
        }
    }
}
