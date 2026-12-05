package kilas.fx;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

/** Runs the actual FXML flow with a temporary picture and no camera or gallery writes. */
public final class UiCheck {
    private static Stage stage;

    public static void main(String[] args) throws Exception {
        var photo = Files.createTempFile("memora-ui-", ".png");
        ImageIO.write(new BufferedImage(320, 200, BufferedImage.TYPE_INT_RGB), "png", photo.toFile());
        var studio = new Memora.Studio();
        Platform.startup(() -> {});
        try {
            fx(() -> {
                stage = new Stage();
                studio.start(stage);
                stage.setWidth(1280);
                stage.setHeight(720);
                click("#menu");
                click("#menu");
                click("#menu");
                return null;
            });
            await(() -> ((Region) find("#sidebar")).getWidth() == 72, "menu ringkas");
            fx(() -> {
                click("#menu");
                for (Node node : stage.getScene().getRoot().lookupAll(".nav-button")) {
                    if ("Guide".equals(node.getUserData())) ((Button) node).fire();
                }
                find(".guide-card");
                click(".home-section .primary");
                // Bypass the native Windows file chooser, keeping the normal asynchronous import.
                var field = Memora.Studio.class.getDeclaredField("capture");
                field.setAccessible(true);
                var capture = (FxCapture) field.get(studio);
                capture.importImages(Collections.nCopies(capture.count(), photo.toFile()));
                return null;
            });
            await(() -> !find("#nextButton").isDisabled(), "impor foto");
            fx(() -> {
                click("#nextButton");
                for (String control : new String[]{"#themes", "#zoom", "#filters", "#play", "#speed"}) {
                    find(control);
                    click(".flow-footer #next");
                }
                find("#bar");
                return null;
            });
            await(() -> stage.getScene().lookup("#save") != null, "hasil ekspor");
            fx(() -> {
                find("#qr");
                click(".flow-footer #next");
                if (!find("#sidebar").isVisible()) throw new AssertionError("Beranda");
                return null;
            });
            System.out.println("Uji UI MEMORA lulus untuk navigasi, impor, delapan tahap, dan kembali ke beranda.");
        } finally {
            fx(() -> { studio.stop(); stage.hide(); return null; });
            Platform.exit();
            Files.deleteIfExists(photo);
        }
    }

    private static Node find(String selector) {
        stage.getScene().getRoot().applyCss();
        Node node = stage.getScene().lookup(selector);
        if (node == null) throw new AssertionError("Komponen tidak ditemukan " + selector);
        return node;
    }

    private static void click(String selector) {
        Button button = (Button) find(selector);
        if (button.isDisabled() || !button.isVisible()) throw new AssertionError(selector);
        button.fire();
    }

    private static void await(Callable<Boolean> ready, String operation) throws Exception {
        for (int i = 0; i < 300; i++) {
            if (fx(ready)) return;
            Thread.sleep(100);
        }
        throw new AssertionError("Waktu habis saat menunggu " + operation);
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }
}
