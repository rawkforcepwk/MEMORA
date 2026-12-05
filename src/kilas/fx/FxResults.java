package kilas.fx;

import java.io.IOException;
import java.nio.file.Path;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import kilas.export.SessionOutput;
import kilas.gallery.GalleryStore;
import kilas.share.SessionShare;

final class FxResults implements AutoCloseable {
    private final SessionOutput output;
    private final Window window;
    private final Runnable changed;
    private final BorderPane root;
    @FXML private ImageView qr;
    @FXML private TextField address;
    @FXML private Label status, motion;
    @FXML private Button retry, save, publish;
    private SessionShare sharing;
    private boolean busy;
    private boolean published;

    FxResults(Window window, SessionOutput output, Runnable changed) {
        this.window = window;
        this.output = output;
        this.changed = changed;
        root = FxViews.load("Results.fxml", this);
        var photo = FxViews.preview(new ImageView(FxViews.image(output.photo)));
        photo.getStyleClass().add("result-photo");
        root.setCenter(photo);

        motion.setVisible(!output.motionQuality().isEmpty());
        motion.setManaged(motion.isVisible());
        motion.setText("Cuplikan MP4 · " + output.motionQuality());
        share();
    }

    Parent view() { return root; }
    boolean busy() { return busy; }

    @FXML private void share() {
        if (sharing != null) return;
        try {
            sharing = SessionShare.start(output.files());
            qr.setImage(FxViews.image(sharing.qr()));
            address.setText(sharing.url());
            address.positionCaret(0);
            retry.setVisible(false);
            retry.setManaged(false);
            status.setText("Tautan aktif selama layar hasil terbuka.");
        } catch (IOException | RuntimeException error) {
            status.setText("QR belum tersedia. Periksa jaringan lokal lalu coba lagi.");
        }
    }

    @FXML private void save() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Pilih folder untuk menyimpan hasil MEMORA");
        var folder = chooser.showDialog(window);
        if (folder != null) {
            run(new Task<>() {
                @Override protected Path call() throws IOException { return output.saveInto(folder.toPath()); }
            }, "Menyimpan berkas…", "Tersimpan di ", false);
        }
    }

    @FXML private void publish() {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
            "Foto ini akan terlihat oleh pengunjung berikutnya di perangkat ini.", ButtonType.YES, ButtonType.NO);
        confirmation.initOwner(window);
        confirmation.setHeaderText("Tampilkan foto di galeri?");
        UIAnimator.animateDialog(confirmation);
        if (confirmation.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        run(new Task<>() {
            @Override protected Path call() throws IOException { return GalleryStore.publish(output.files().get(0)); }
        }, "Menambahkan ke galeri…", "", true);
    }

    private void run(Task<Path> task, String message, String prefix, boolean gallery) {
        busy = true;
        updateActions();
        status.setText(message);
        task.setOnSucceeded(event -> {
            if (gallery) {
                published = true;
                publish.setText("Sudah tampil di galeri");
                status.setText("Foto ditambahkan ke galeri.");
            } else {
                status.setText(prefix + task.getValue());
            }
            busy = false;
            updateActions();
        });
        task.setOnFailed(event -> {
            status.setText(gallery ? "Gagal menambahkan foto ke galeri." : "Gagal menyimpan berkas ke folder ini.");
            busy = false;
            updateActions();
        });
        FxViews.start(task, "memora-save");
    }

    private void updateActions() {
        save.setDisable(busy);
        publish.setDisable(busy || published);
        changed.run();
    }

    @Override public void close() {
        if (sharing != null) sharing.close();
        try {
            output.close();
        } catch (IOException error) {
            System.err.println("Berkas sementara MEMORA gagal dibersihkan: " + error);
        }
    }
}
