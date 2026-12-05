package kilas.fx;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javafx.beans.binding.Bindings;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import kilas.edit.CustomFrame;
import kilas.edit.PhotoSheet;

final class FxHome {
    private static final int PREVIEW_EDGE = 336;
    private static final String[][] GUIDE = {
        {"Sesi foto", "Ambil foto dengan kamera atau impor dari perangkat."},
        {"Pilih bingkai", "Gunakan desain bawaan atau bingkai PNG yang kamu tambahkan."},
        {"Tata letak", "Geser dan sesuaikan foto di setiap slot."},
        {"Filter foto", "Pilih warna untuk setiap foto."},
        {"Video frame", "Putar cuplikan sebelum jepretan pada bingkai."},
        {"Timelapse", "Atur kecepatan dan tinjau urutan foto."},
        {"Pemrosesan", "Tunggu sampai foto dan video siap disimpan."},
        {"Hasil akhir", "Simpan berkas atau pindai kode QR untuk mengunduh."}
    };

    private final Runnable start;
    private final BiConsumer<PhotoSheet.Theme, Integer> builtin;
    private final BiConsumer<CustomFrame, Integer> custom;
    private final Consumer<String> navigate;
    @FXML private TilePane steps;
    @FXML private TilePane thumbnails;
    @FXML private Button add;
    @FXML private Label state;
    private ScrollPane catalog;
    private int selectedSlots = 4;

    FxHome(Runnable start, BiConsumer<PhotoSheet.Theme, Integer> builtin,
           BiConsumer<CustomFrame, Integer> custom, Consumer<String> navigate) {
        this.start = start;
        this.builtin = builtin;
        this.custom = custom;
        this.navigate = navigate;
    }

    Parent view(String page) {
        if (page.equals("Frames") && catalog != null) return catalog;
        Parent content = switch (page) {
            case "Home" -> FxViews.load("Home.fxml", this);
            case "Guide" -> guide();
            case "Frames" -> frames();
            case "Gallery" -> FxViews.load("Gallery.fxml", new GalleryController());
            default -> throw new IllegalArgumentException("Halaman tidak dikenal: " + page);
        };
        ScrollPane scroll = FxViews.scroll(content);
        scroll.setFitToHeight(page.equals("Home"));
        scroll.setPannable(true);
        scroll.getStyleClass().add("page-scroll");
        scroll.getStylesheets().add(FxHome.class.getResource("home.css").toExternalForm());
        if (page.equals("Frames")) catalog = scroll;
        return scroll;
    }

    @FXML private void begin() { start.run(); }
    @FXML private void openGuide() { navigate.accept("Guide"); }

    private VBox guide() {
        VBox page = FxViews.load("Guide.fxml", this);
        steps.prefTileWidthProperty().bind(Bindings.createDoubleBinding(() -> {
            int columns = steps.getWidth() >= 848 ? 4 : 2;
            return tileWidth(steps, columns);
        }, steps.widthProperty()));
        for (int i = 0; i < GUIDE.length; i++) {
            VBox item = new VBox(8,
                FxViews.label(String.format(Locale.ROOT, "%02d", i + 1), "guide-number"),
                FxViews.label(GUIDE[i][0], "card-title"),
                FxViews.label(GUIDE[i][1], "section-caption"));
            item.getStyleClass().add("guide-card");
            steps.getChildren().add(item);
        }
        return page;
    }

    private VBox frames() {
        VBox page = FxViews.load("Frames.fxml", this);
        fitTiles(thumbnails);
        for (PhotoSheet.Layout layout : PhotoSheet.Layout.values()) {
            for (PhotoSheet.Theme theme : PhotoSheet.Theme.values()) {
                var preview = PhotoSheet.render(List.of(), layout, theme, List.of(), List.of(), PREVIEW_EDGE);
                thumbnails.getChildren().add(tile(layout.toString(), theme.toString(), FxViews.image(preview),
                    () -> builtin.accept(theme, layout.count)));
            }
        }
        return page;
    }

    @FXML private void importFrame() {
        var owner = add.getScene().getWindow();
        ChoiceDialog<Integer> question = new ChoiceDialog<>(selectedSlots, 3, 4, 5);
        question.initOwner(owner);
        question.setTitle("Tambah bingkai");
        question.setHeaderText("Berapa slot foto pada bingkai?");
        question.setContentText("Jumlah slot");
        UIAnimator.animateDialog(question);
        Integer count = question.showAndWait().orElse(null);
        if (count == null) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Pilih bingkai PNG");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Bingkai PNG", "*.png"));
        File selection = chooser.showOpenDialog(owner);
        if (selection == null) return;
        add.setDisable(true);
        state.setText("Membaca bingkai PNG…");
        state.setVisible(true);
        run(() -> {
            CustomFrame frame = CustomFrame.read(selection.toPath(), count);
            return new ImportedFrame(frame, FxViews.image(frame.preview(PREVIEW_EDGE)));
        }, result -> {
            selectedSlots = count;
            Button card = tile(result.frame().name(), count + " foto · PNG", result.preview(),
                () -> custom.accept(result.frame(), count));
            thumbnails.getChildren().add(0, card);
            catalog.setVvalue(0);
            UIAnimator.slideAndFadeIn(card, 6, 180);
            add.setDisable(false);
            state.setVisible(false);
        }, error -> {
            add.setDisable(false);
            state.setText(error.getMessage() == null ? "Bingkai PNG tidak dapat dibuka." : error.getMessage());
        });
    }

    static void fitTiles(TilePane grid) {
        grid.prefTileWidthProperty().bind(Bindings.createDoubleBinding(() -> {
            double available = grid.getWidth() + grid.getHgap();
            int columns = Math.max(1, (int) (available / (170 + grid.getHgap())));
            return tileWidth(grid, columns);
        }, grid.widthProperty()));
    }

    private static double tileWidth(TilePane grid, int columns) {
        // Leave room for JavaFX to round each tile at fractional Windows display scales.
        return Math.max(1, Math.floor((grid.getWidth() + grid.getHgap()) / columns - grid.getHgap()) - 1);
    }

    static Button tile(String title, String detail, Image preview, Runnable action) {
        StackPane picture = new StackPane();
        picture.getStyleClass().add("tile-preview");
        if (preview != null) picture.getChildren().add(image(preview, 144, 156));
        Label name = new Label(title);
        name.getStyleClass().add("card-title");
        name.setMinWidth(0);
        VBox graphic = new VBox(6, picture, name, FxViews.label(detail, "tile-caption"));
        graphic.setAlignment(Pos.TOP_CENTER);
        graphic.setMinWidth(0);
        Button tile = FxViews.button("", action, "tile-card");
        tile.setGraphic(graphic);
        tile.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tile.setAccessibleText(title + ", " + detail);
        return tile;
    }

    static ImageView image(Image source, int width, int height) {
        ImageView view = new ImageView(source);
        view.setFitWidth(width);
        view.setFitHeight(height);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        return view;
    }

    static <T> void run(Callable<T> job, Consumer<T> success, Consumer<Throwable> failure) {
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception { return job.call(); }
        };
        task.setOnSucceeded(event -> success.accept(task.getValue()));
        task.setOnFailed(event -> failure.accept(task.getException()));
        FxViews.start(task, "memora-home-io");
    }

    private record ImportedFrame(CustomFrame frame, Image preview) {}
}
