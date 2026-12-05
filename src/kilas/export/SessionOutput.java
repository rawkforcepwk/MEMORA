package kilas.export;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;
import kilas.capture.PhotoSession.Shot;
import kilas.edit.PhotoSheet;
import kilas.edit.SessionEdit;

public final class SessionOutput implements AutoCloseable {
    private final Path directory;
    private final List<Path> files;
    private final MotionVideo.Format motion;
    public final BufferedImage photo;

    private SessionOutput(Path directory, List<Path> files, BufferedImage photo, MotionVideo.Format motion) {
        this.directory = directory;
        this.files = List.copyOf(files);
        this.photo = photo;
        this.motion = motion;
    }

    public List<Path> files() { return files; }
    public String motionQuality() { return motion == null ? "" : motion.label(); }

    public static SessionOutput create(SessionEdit edit, IntConsumer progress) throws IOException {
        List<Shot> shots = edit.shots();
        List<BufferedImage> stills = shots.stream().map(Shot::still).toList();
        var placements = edit.placements();
        var filters = edit.filters();
        var videoFilters = Collections.nCopies(shots.size(), edit.videoFilter);
        BufferedImage photo = edit.render(stills, filters, 0);
        var motion = MotionVideo.format(shots);
        int gifFrames = motion == null ? 1 : Math.min(50, Math.max(2, motion.fps() * 2));
        var timelapse = new java.util.ArrayList<BufferedImage>();
        var size = edit.timelapseSize(1920);
        for (int i = 0; i < stills.size(); i++) {
            timelapse.add(PhotoSheet.single(stills.get(i), placements.get(i), filters.get(i), size.width, size.height));
        }
        Path directory = Files.createTempDirectory("memora-session-");
        try {
            var files = new java.util.ArrayList<>(MediaExport.write(directory, photo, gifFrames, index -> {
                List<BufferedImage> moments = shots.stream()
                    .map(shot -> shot.atFraction(index / (double) gifFrames)).toList();
                return edit.render(moments, videoFilters, 900);
            }, timelapse, edit.holdMillis(), value -> progress.accept(motion == null ? value : value * 70 / 100)));
            if (motion != null) {
                Path video = directory.resolve("memora-cuplikan.mp4");
                MotionVideo.write(video, shots, edit.videoFilter, motion, progress);
                files.add(video);
                progress.accept(100);
            }
            return new SessionOutput(directory, files, photo, motion);
        } catch (IOException | RuntimeException error) {
            try {
                deleteDirectory(directory);
            } catch (IOException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
    }

    public Path saveInto(Path parent) throws IOException {
        Path target = Files.createTempDirectory(parent, "MEMORA-");
        try {
            for (Path file : files) Files.copy(file, target.resolve(file.getFileName()));
            return target;
        } catch (IOException error) {
            try {
                deleteDirectory(target);
            } catch (IOException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
    }

    private static void deleteDirectory(Path path) throws IOException {
        List<Path> children;
        try (var items = Files.list(path)) {
            children = items.toList();
        }
        for (Path child : children) Files.deleteIfExists(child);
        Files.deleteIfExists(path);
    }

    @Override
    public void close() throws IOException {
        deleteDirectory(directory);
    }
}
