package kilas.fx;

import java.awt.image.BufferedImage;
import java.util.List;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import kilas.edit.CustomFrame;
import kilas.edit.PhotoSheet;
import kilas.edit.SessionEdit;
import kilas.export.StudioSelfTest;

public final class Memora {
    private Memora() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--self-test")) StudioSelfTest.run();
        else Application.launch(Studio.class, args);
    }

    public static final class Studio extends Application {
        private static final String[] STEPS = {"Sesi foto", "Pilih bingkai", "Tata letak", "Filter foto",
            "Video frame", "Timelapse", "Pemrosesan", "Hasil akhir"};
        private final ShellController shell = new ShellController(this::openPage);
        private Stage window;
        private FxHome home;
        private FxCapture capture;
        private FxEditor editor;
        private FxResults results;
        private SessionEdit edit;
        private PhotoSheet.Theme frameTheme;
        private CustomFrame customFrame;
        private boolean pendingFrame;
        private boolean processing;
        private int step = -1;

        @Override public void start(Stage stage) {
            window = stage;
            Parent root = FxViews.load("Shell.fxml", shell);
            capture = new FxCapture(this::refreshActions, () -> openPage("Frames"), this::advance, this::draft);
            home = new FxHome(this::startSession, (theme, count) -> selectFrame(theme, null, count),
                (frame, count) -> selectFrame(null, frame, count), this::openPage);
            shell.back.setOnAction(event -> previous());
            shell.next.setOnAction(event -> advance());
            Scene scene = new Scene(root, 1180, 760);
            scene.getStylesheets().add(Memora.class.getResource("/kilas/fx/memora.css").toExternalForm());
            stage.setScene(scene);
            stage.setMinWidth(940);
            stage.setMinHeight(650);
            stage.setTitle("MEMORA Studio");
            stage.setOnCloseRequest(event -> {
                if (occupied()) event.consume();
            });
            openPage("Home");
            stage.show();
        }

        @Override public void stop() {
            if (capture != null) capture.stopCamera();
            closeEditor();
            closeResults();
        }

        private void openPage(String page) {
            if (occupied()) return;
            capture.stopCamera();
            step = -1;
            shell.browse(page);
            shell.present(home.view(page));
        }

        private void startSession() {
            step = 0;
            showStep();
        }

        private void selectFrame(PhotoSheet.Theme theme, CustomFrame frame, int count) {
            if (!capture.shots().isEmpty() && capture.count() != count) {
                Alert warning = new Alert(Alert.AlertType.INFORMATION,
                    "Sesi ini memakai " + capture.count() + " slot. Pilih bingkai dengan jumlah slot yang sama.");
                warning.initOwner(window);
                UIAnimator.animateDialog(warning);
                warning.showAndWait();
                return;
            }
            capture.setCount(count);
            frameTheme = theme;
            customFrame = frame;
            pendingFrame = true;
            startSession();
        }

        private void showStep() {
            closeEditor();
            shell.session((step + 1) + " / " + STEPS.length + "  ·  " + STEPS[step], step != 0);
            if (step == 0) {
                shell.present(capture.view(frameTheme != null || customFrame != null));
            } else if (step <= 5) {
                editor = new FxEditor(edit, step);
                shell.present(editor.view());
            } else if (step == 7) {
                shell.present(results.view());
            }
            refreshActions();
        }

        private boolean occupied() {
            return processing || (step == 0 && capture != null && capture.busy())
                || (step == 7 && results != null && results.busy());
        }

        private void refreshActions() {
            boolean busy = occupied();
            shell.back.setText(step == 0 ? "Beranda" : "Kembali");
            shell.back.setDisable(busy);
            shell.next.setDisable(busy || (step == 0 && !capture.ready()));
            shell.next.setText(switch (step) {
                case 5 -> "Buat hasil";
                case 6 -> processing ? "Memproses…" : "Coba lagi";
                case 7 -> "Ke beranda";
                default -> "Lanjutkan";
            });
        }

        private void advance() {
            if (occupied() || step < 0) return;
            if (step == 7) {
                closeResults();
                capture.clear();
                edit = null;
                frameTheme = null;
                customFrame = null;
                pendingFrame = false;
                openPage("Home");
                return;
            }
            if (step == 0) {
                if (!capture.ready()) return;
                var shots = capture.shots();
                capture.stopCamera();
                if (edit == null || edit.layout.count != shots.size()) edit = new SessionEdit(shots);
                else edit.updateShots(shots);
                if (pendingFrame) {
                    if (customFrame != null) edit.useCustomFrame(customFrame);
                    else edit.useTheme(frameTheme);
                    pendingFrame = false;
                }
            }
            if (step >= 5) process();
            else {
                step++;
                showStep();
            }
        }

        private void previous() {
            if (occupied() || step < 0) return;
            if (step == 0) {
                openPage("Home");
            } else {
                if (step == 7) {
                    closeResults();
                    step = 5;
                } else {
                    step--;
                }
                showStep();
            }
        }

        private BufferedImage draft(List<BufferedImage> photos) {
            int count = capture == null ? 4 : capture.count();
            if (!pendingFrame && edit != null && edit.layout.count == count) {
                return edit.render(photos, edit.filters(), 670);
            }
            if (customFrame != null) return customFrame.preview(photos, 670);
            PhotoSheet.Layout layout = switch (count) {
                case 3 -> PhotoSheet.Layout.STRIP;
                case 5 -> PhotoSheet.Layout.STORY;
                default -> PhotoSheet.Layout.GRID;
            };
            return PhotoSheet.render(photos, layout,
                frameTheme == null ? PhotoSheet.Theme.LAVENDER : frameTheme, List.of(), List.of(), 670);
        }

        private void process() {
            step = 6;
            processing = true;
            showStep();
            var export = new ProcessingController();
            shell.present(FxViews.load("Processing.fxml", export));
            export.start(edit, output -> {
                processing = false;
                results = new FxResults(window, output, this::refreshActions);
                step = 7;
                showStep();
            }, () -> {
                processing = false;
                refreshActions();
            });
        }

        private void closeEditor() {
            if (editor != null) editor.stop();
            editor = null;
        }

        private void closeResults() {
            if (results != null) results.close();
            results = null;
        }
    }
}
