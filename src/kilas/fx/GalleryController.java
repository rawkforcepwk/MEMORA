package kilas.fx;

import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import kilas.gallery.GalleryStore;
import kilas.gallery.GalleryStore.Entry;

final class GalleryController {
    private static final int PAGE_SIZE = 12;
    private static final DateTimeFormatter DATE =
        DateTimeFormatter.ofPattern("d MMM uuuu · HH:mm", Locale.forLanguageTag("id-ID"))
            .withZone(ZoneId.systemDefault());

    @FXML private VBox gallery;
    @FXML private HBox paging;
    @FXML private Button previous;
    @FXML private Button next;
    @FXML private Label pageNumber;
    private int index;

    @FXML private void initialize() { load(0); }
    @FXML private void previousPage() { load(index - 1); }
    @FXML private void nextPage() { load(index + 1); }

    private void load(int requestedIndex) {
        paging.setVisible(false);
        gallery.getChildren().setAll(empty("Memuat galeri…", null));
        FxHome.run(() -> galleryPage(requestedIndex), page -> {
            index = page.data().index();
            if (page.cards().isEmpty()) {
                gallery.getChildren().setAll(empty("Belum ada foto di galeri",
                    "Pilih Tampilkan di galeri dari layar hasil sesi."));
                return;
            }
            TilePane thumbnails = new TilePane(16, 16);
            FxHome.fitTiles(thumbnails);
            for (GalleryPhoto photo : page.cards()) {
                thumbnails.getChildren().add(FxHome.tile(photo.preview() == null ? "Foto tidak tersedia" : "Lihat foto",
                    DATE.format(photo.entry().addedAt()), photo.preview(), () -> inspect(photo.entry())));
            }
            gallery.getChildren().setAll(thumbnails);
            UIAnimator.fadeIn(thumbnails, 170);
            previous.setDisable(index == 0);
            next.setDisable(!page.data().hasNext());
            pageNumber.setText("Halaman " + (index + 1));
            paging.setVisible(index > 0 || page.data().hasNext());
        }, error -> gallery.getChildren().setAll(empty("Galeri belum bisa dibuka",
            "Buka kembali galeri setelah memeriksa penyimpanan.")));
    }

    private void inspect(Entry entry) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(gallery.getScene().getWindow());
        dialog.setTitle("Foto MEMORA");
        dialog.setHeaderText(DATE.format(entry.addedAt()));
        ButtonType remove = new ButtonType("Hapus dari galeri");
        dialog.getDialogPane().getButtonTypes().setAll(remove, ButtonType.CLOSE);
        Label pending = FxViews.label("Memuat foto…", "section-caption");
        StackPane photo = new StackPane(pending);
        photo.setPrefSize(510, 425);
        dialog.getDialogPane().setContent(photo);
        FxHome.run(() -> FxViews.image(GalleryStore.preview(entry, 1080)),
            preview -> photo.getChildren().setAll(FxHome.image(preview, 510, 425)),
            error -> pending.setText("Foto tidak tersedia."));
        UIAnimator.animateDialog(dialog);
        if (dialog.showAndWait().orElse(ButtonType.CLOSE) == remove) delete(entry);
    }

    private void delete(Entry entry) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Hapus foto ini dari galeri MEMORA?",
            ButtonType.OK, ButtonType.CANCEL);
        confirm.initOwner(gallery.getScene().getWindow());
        confirm.setTitle("Hapus foto");
        confirm.setHeaderText(null);
        UIAnimator.animateDialog(confirm);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        FxHome.run(() -> {
            GalleryStore.remove(entry);
            return null;
        }, unused -> load(index), error -> {
            Alert message = new Alert(Alert.AlertType.ERROR, "Foto tidak dapat dihapus dari galeri.");
            message.initOwner(gallery.getScene().getWindow());
            UIAnimator.animateDialog(message);
            message.show();
        });
    }

    private static GalleryPage galleryPage(int index) throws IOException {
        GalleryStore.Page page = GalleryStore.page(index, PAGE_SIZE);
        ArrayList<GalleryPhoto> cards = new ArrayList<>();
        for (Entry entry : page.entries()) {
            Image preview = null;
            try {
                preview = FxViews.image(GalleryStore.preview(entry, 250));
            } catch (IOException unreadable) {
                // Keep a missing photo visible and removable.
            }
            cards.add(new GalleryPhoto(entry, preview));
        }
        return new GalleryPage(page, cards);
    }

    private static VBox empty(String title, String detail) {
        VBox pane = new VBox(7, FxViews.label(title, "card-title"));
        if (detail != null) pane.getChildren().add(FxViews.label(detail, "section-caption"));
        pane.setAlignment(Pos.CENTER);
        pane.getStyleClass().add("empty-state");
        return pane;
    }

    private record GalleryPhoto(Entry entry, Image preview) {}
    private record GalleryPage(GalleryStore.Page data, List<GalleryPhoto> cards) {}
}
