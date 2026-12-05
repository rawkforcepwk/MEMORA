package kilas.fx;

import java.awt.image.BufferedImage;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import kilas.capture.CameraSettings;
import kilas.capture.PhotoSession;

final class FxCapture {
    private record State(List<PhotoSession.Shot> shots, int count, int revision, boolean counting,
                         boolean cameraRequested, boolean cameraClosing, BufferedImage live,
                         int seconds, boolean flash, PhotoSession.CameraMode mode, String message) {}

    private final PhotoSession session;
    private final AtomicReference<State> pending = new AtomicReference<>();
    private final AtomicBoolean scheduled = new AtomicBoolean();
    private final Runnable updated;
    private final Function<List<BufferedImage>, BufferedImage> renderFrame;
    private final HBox root;
    private final GridPane settings;
    @FXML private ImageView live, frame;
    @FXML private Label placeholder, countdown, quality, tally, status;
    @FXML private Rectangle flash;
    @FXML private HBox thumbnails;
    @FXML private ComboBox<Integer> count, delay, shot, fps;
    @FXML private ComboBox<String> device;
    @FXML private ComboBox<CameraSettings.Backend> driver;
    @FXML private ComboBox<CameraSettings.Resolution> resolution;
    @FXML private Button openFrame, camera, importButton, shoot, settingsButton, nextButton, retake, reset;
    private final boolean animate = !Boolean.getBoolean("memora.reduceMotion");
    private State state;
    private boolean fixedCount;
    private boolean importing;
    private boolean syncingCount;
    private String importMessage;
    private int renderedRevision = -1;
    private int shownSecond;
    private boolean previousFlash;
    private BufferedImage displayed;
    private ParallelTransition countAnimation;
    private FadeTransition flashAnimation;
    private Dialog<ButtonType> settingsDialog;

    FxCapture(Runnable updated, Runnable openFrames, Runnable next,
              Function<List<BufferedImage>, BufferedImage> renderFrame) {
        this.updated = updated;
        this.renderFrame = renderFrame;
        this.session = new PhotoSession(this::captureChanged);
        this.state = snapshot();

        root = FxViews.load("Capture.fxml", this);
        settings = FxViews.load("CaptureSettings.fxml", this);
        openFrame.setOnAction(event -> openFrames.run());
        nextButton.setOnAction(event -> next.run());
        shot.valueProperty().addListener(ignored -> highlightShot());
        count.getItems().setAll(3, 4, 5);
        delay.getItems().setAll(3, 5, 10);
        fps.getItems().setAll(30, 60, 120);
        device.getItems().setAll(IntStream.rangeClosed(1, CameraSettings.DEVICE_SLOTS)
            .mapToObj(index -> "Kamera " + index).toList());
        driver.getItems().setAll(CameraSettings.Backend.values());
        resolution.getItems().setAll(CameraSettings.Resolution.values());
        var defaults = CameraSettings.DEFAULT;
        count.setValue(state.count());
        delay.setValue(3);
        device.getSelectionModel().select(defaults.index());
        driver.setValue(defaults.backend());
        resolution.setValue(defaults.resolution());
        fps.setValue(defaults.maxFps());
        count.setOnAction(event -> {
            if (!syncingCount && count.getValue() != null) setCount(count.getValue());
        });
        delay.setOnAction(event -> {
            Integer selectedDelay = delay.getValue();
            if (selectedDelay != null) dispatch(() -> session.setDelay(selectedDelay));
        });
    }

    Parent view(boolean fixedCount) {
        this.fixedCount = fixedCount;
        renderedRevision = -1;
        refresh();
        return root;
    }

    List<PhotoSession.Shot> shots() { return state.shots(); }
    int count() { return state.count(); }
    boolean busy() { return importing || state.counting(); }
    boolean ready() { return !busy() && shots().size() == count(); }

    void setCount(int total) {
        mutate(() -> session.setCount(total));
    }

    void stopCamera() {
        mutate(session::stopCamera);
    }

    void clear() {
        importMessage = null;
        mutate(session::clear);
    }

    @FXML private void takePhoto() {
        importMessage = null;
        dispatch(() -> {
            if (session.counting()) session.cancelCountdown();
            else session.startSeries();
        });
    }

    @FXML private void retakePhoto() {
        Integer selected = shot.getValue();
        if (selected == null) return;
        importMessage = null;
        if (settingsDialog != null) settingsDialog.close();
        dispatch(() -> session.retake(selected - 1));
    }

    @FXML private void showSettings() {
        Dialog<ButtonType> dialog = new Dialog<>();
        settingsDialog = dialog;
        dialog.initOwner(root.getScene().getWindow());
        dialog.setTitle("Pengaturan kamera dan sesi foto");
        dialog.getDialogPane().setContent(settings);
        dialog.getDialogPane().getButtonTypes().add(new ButtonType("Tutup", ButtonType.CLOSE.getButtonData()));
        UIAnimator.animateDialog(dialog);
        dialog.showAndWait();
        dialog.getDialogPane().setContent(null);
        settingsDialog = null;
    }

    @FXML private void showPhoneHelp() {
        showAlert(Alert.AlertType.INFORMATION, "Kamera HP dan perangkat eksternal", """
            Sambungkan kamera USB atau capture card hingga muncul sebagai webcam di Windows.
            Untuk Android, gunakan kamera terhubung di Windows 11 atau mode Webcam USB jika tersedia.
            Untuk iPhone, gunakan webcam virtual yang kompatibel dengan Windows.

            Matikan kamera MEMORA sebelum mengganti sumber, lalu pilih perangkat dan cek pratinjau.
            Jika perlu, coba driver Media Foundation atau DirectShow.
            """);
    }

    @FXML private void confirmClear() {
        if (showAlert(Alert.AlertType.CONFIRMATION, "Kosongkan sesi?",
                "Foto yang belum disimpan dari sesi ini akan dihapus.")) clear();
    }

    private boolean showAlert(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type, message);
        if (settings.getScene() != null) alert.initOwner(settings.getScene().getWindow());
        else if (root.getScene() != null) alert.initOwner(root.getScene().getWindow());
        alert.setTitle(title);
        alert.setHeaderText(null);
        UIAnimator.animateDialog(alert);
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    @FXML private void toggleCamera() {
        importMessage = null;
        CameraSettings requested = new CameraSettings(device.getSelectionModel().getSelectedIndex(),
            driver.getValue(), resolution.getValue(), fps.getValue());
        dispatch(() -> {
            if (session.cameraClosing()) return;
            if (!session.cameraRequested()) session.setCameraSettings(requested);
            session.toggleCamera();
        });
    }

    @FXML private void choosePhotos() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Impor foto");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
            "Foto JPG, PNG, GIF, BMP", "*.jpg", "*.jpeg", "*.png", "*.gif", "*.bmp"));
        List<File> files = chooser.showOpenMultipleDialog(root.getScene().getWindow());
        if (files != null) importImages(files);
    }

    void importImages(List<File> files) {
        if (files.isEmpty() || busy()) return;
        int remaining = count() - shots().size();
        if (files.size() > remaining) {
            importMessage = "Pilih paling banyak " + remaining + " foto untuk slot yang tersisa.";
            refresh();
            return;
        }
        importing = true;
        importMessage = "Membaca foto…";
        refresh();
        Task<List<BufferedImage>> read = new Task<>() {
            @Override
            protected List<BufferedImage> call() throws IOException {
                List<BufferedImage> images = new ArrayList<>();
                for (File file : files) images.add(readImage(file));
                return images;
            }
        };
        read.setOnSucceeded(event -> {
            List<BufferedImage> images = read.getValue();
            importing = false;
            importMessage = null;
            mutate(() -> session.addImports(images));
        });
        read.setOnFailed(event -> {
            importing = false;
            importMessage = "Salah satu gambar tidak dapat dibaca. Coba berkas lain.";
            refresh();
        });
        FxViews.start(read, "memora-import-fx");
    }

    private State snapshot() {
        return new State(session.shots(), session.count(), session.revision(), session.counting(),
            session.cameraRequested(), session.cameraClosing(), session.live(), session.secondsLeft(),
            session.flashing(), session.cameraMode(), session.message());
    }

    private void captureChanged() {
        pending.set(snapshot());
        scheduleSnapshot();
    }

    private void scheduleSnapshot() {
        if (scheduled.compareAndSet(false, true)) Platform.runLater(this::applySnapshot);
    }

    private void applySnapshot() {
        scheduled.set(false);
        acceptLatest();
        if (pending.get() != null) scheduleSnapshot();
    }

    private void acceptLatest() {
        State latest = pending.getAndSet(null);
        if (latest == null) return;
        state = latest;
        if (root.getScene() != null) refresh();
    }

    private static void dispatch(Runnable action) {
        SwingUtilities.invokeLater(action);
    }

    private void mutate(Runnable action) {
        // Only short metadata operations run synchronously. Camera I/O stays on PhotoSession's worker.
        try {
            SwingUtilities.invokeAndWait(() -> {
                action.run();
                pending.set(snapshot());
            });
            acceptLatest();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Pembaruan sesi terhenti.", error);
        } catch (InvocationTargetException error) {
            throw new IllegalStateException("Pembaruan sesi gagal.", error.getCause());
        }
    }

    private void refresh() {
        if (renderedRevision != state.revision()) {
            renderedRevision = state.revision();
            refreshShots();
        }
        boolean running = state.cameraRequested();
        boolean hasLive = state.live() != null;
        boolean hasShots = !shots().isEmpty();
        BufferedImage image = hasLive ? state.live() : hasShots ? shots().get(shots().size() - 1).still() : null;
        if (displayed != image) {
            displayed = image;
            live.setImage(image == null ? null : FxViews.image(image));
        }
        live.setScaleX(hasLive ? -1 : 1);
        placeholder.setVisible(image == null);
        showCountdown(state.seconds(), state.flash());

        camera.setText(running ? "Matikan kamera" : "Nyalakan kamera");
        camera.setDisable(busy() || state.cameraClosing());
        boolean lockedDevice = running || state.cameraClosing() || importing;
        for (ComboBox<?> control : List.of(device, driver, resolution, fps)) control.setDisable(lockedDevice);
        PhotoSession.CameraMode mode = state.mode();
        quality.setText(mode == null ? "Kamera belum aktif"
            : mode.width() + " × " + mode.height() + (mode.fps() == 0 ? "" : " · " + mode.fps() + " FPS"));
        importButton.setDisable(busy() || ready());
        openFrame.setDisable(busy());
        shoot.setText(state.counting() ? "Batalkan" : "Ambil foto");
        shoot.setDisable(importing || !state.counting() && (!hasLive || ready()));
        count.setDisable(fixedCount || busy() || hasShots);
        delay.setDisable(busy());
        settingsButton.setDisable(busy());
        shot.setDisable(busy() || !hasShots);
        retake.setDisable(busy() || !hasLive || !hasShots);
        reset.setDisable(busy() || !hasShots);
        nextButton.setDisable(!ready());
        status.setText(importMessage == null ? state.message() : importMessage);
        updated.run();
    }

    private void refreshShots() {
        syncingCount = true;
        count.setValue(count());
        syncingCount = false;
        Integer selected = shot.getValue();
        List<PhotoSession.Shot> photos = shots();
        shot.getItems().setAll(IntStream.rangeClosed(1, photos.size()).boxed().toList());
        shot.setValue(photos.isEmpty() ? null : selected == null ? 1 : Math.min(selected, photos.size()));
        thumbnails.getChildren().clear();
        if (!photos.isEmpty()) {
            for (int index = 0; index < photos.size(); index++) {
                int number = index + 1;
                var preview = new ImageView(FxViews.image(thumbnail(photos.get(index).still())));
                preview.setFitWidth(38);
                preview.setFitHeight(28);
                preview.setPreserveRatio(true);
                var select = FxViews.button(Integer.toString(number), () -> shot.setValue(number), "thumbnail");
                select.setAccessibleText("Pilih foto " + number + " untuk foto ulang");
                select.setGraphic(preview);
                thumbnails.getChildren().add(select);
            }
        }
        highlightShot();
        tally.setText(photos.size() + " / " + count() + " foto");
        frame.setImage(FxViews.image(renderFrame.apply(photos.stream().map(PhotoSession.Shot::still).toList())));
    }

    private void highlightShot() {
        var buttons = thumbnails.getChildren();
        var selected = PseudoClass.getPseudoClass("selected");
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).pseudoClassStateChanged(selected, shot.getValue() != null && shot.getValue() == i + 1);
        }
    }

    private static BufferedImage thumbnail(BufferedImage original) {
        double scale = Math.min(76.0 / original.getWidth(), 56.0 / original.getHeight());
        int width = Math.max(1, (int) Math.round(original.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(original.getHeight() * scale));
        BufferedImage sample = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = sample.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(original, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return sample;
    }

    private void showCountdown(int second, boolean triggered) {
        if (second != shownSecond) {
            shownSecond = second;
            if (countAnimation != null) countAnimation.stop();
            countdown.setVisible(second > 0);
            if (second > 0) {
                countdown.setText(Integer.toString(second));
                if (animate) {
                    var scale = new ScaleTransition(Duration.millis(180), countdown);
                    scale.setFromX(0.84);
                    scale.setFromY(0.84);
                    scale.setToX(1);
                    scale.setToY(1);
                    scale.setInterpolator(Interpolator.EASE_OUT);
                    var fade = new FadeTransition(Duration.millis(180), countdown);
                    fade.setInterpolator(Interpolator.EASE_OUT);
                    fade.setFromValue(0.45);
                    fade.setToValue(1);
                    countAnimation = new ParallelTransition(scale, fade);
                    countAnimation.play();
                }
            }
        }
        if (animate && triggered && !previousFlash) {
            if (flashAnimation != null) flashAnimation.stop();
            flashAnimation = new FadeTransition(Duration.millis(200), flash);
            flashAnimation.setInterpolator(Interpolator.EASE_OUT);
            flashAnimation.setFromValue(0.67);
            flashAnimation.setToValue(0);
            flashAnimation.play();
        }
        previousFlash = triggered;
    }

    private static BufferedImage readImage(File file) throws IOException {
        try (var input = ImageIO.createImageInputStream(file)) {
            if (input == null) throw new IOException("Gambar tidak dapat dibuka.");
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Format gambar tidak dikenal.");
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int largest = Math.max(reader.getWidth(0), reader.getHeight(0));
                int sample = (int) Math.max(1, (largest + 1599L) / 1600L);
                var options = reader.getDefaultReadParam();
                options.setSourceSubsampling(sample, sample, 0, 0);
                return reader.read(0, options);
            } finally {
                reader.dispose();
            }
        }
    }
}
