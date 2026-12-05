package kilas.fx;

import java.util.function.Consumer;
import javafx.beans.binding.Bindings;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import kilas.edit.SessionEdit;
import kilas.export.SessionOutput;

final class ProcessingController {
    @FXML private ProgressBar bar;
    @FXML private Label state, percent;

    void start(SessionEdit edit, Consumer<SessionOutput> done, Runnable failed) {
        Task<SessionOutput> job = new Task<>() {
            @Override protected SessionOutput call() throws Exception {
                return SessionOutput.create(edit, value -> updateProgress(value, 100));
            }
        };
        bar.progressProperty().bind(job.progressProperty());
        percent.textProperty().bind(Bindings.max(0, job.progressProperty()).multiply(100).asString("%.0f%%"));
        job.setOnSucceeded(event -> done.accept(job.getValue()));
        job.setOnFailed(event -> {
            System.err.println("Ekspor MEMORA gagal: " + job.getException());
            state.setText("Ekspor gagal. Klik Coba lagi.");
            percent.setVisible(false);
            failed.run();
        });
        FxViews.start(job, "memora-export");
    }
}
