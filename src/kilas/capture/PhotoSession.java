package kilas.capture;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.locks.LockSupport;
import javax.swing.SwingWorker;
import javax.swing.Timer;

public final class PhotoSession implements AutoCloseable {
    public static final int CLIP_FRAMES = 20;
    public static final int MAX_FPS = CameraSettings.MAX_FPS;
    public static final int MOTION_MAX_EDGE = Camera.MOTION_MAX_EDGE;
    private static final long STALE = 1_500_000_000L;
    private static final long PREVIEW_INTERVAL = 33_000_000L;

    public record Shot(BufferedImage still, List<BufferedImage> clip) {
        public BufferedImage at(int frame) {
            return atFraction((double) frame / CLIP_FRAMES);
        }

        public BufferedImage atFraction(double fraction) {
            if (clip.isEmpty()) return still;
            double bounded = Math.max(0, Math.min(1, fraction));
            if (clip instanceof MotionClip motion) return motion.nearest(bounded);
            return clip.get(Math.min((int) Math.round(bounded * clip.size()), clip.size() - 1));
        }

        public double clipFps() {
            return clip.size() / 2.0;
        }
    }

    public record CameraMode(int width, int height, int fps) {}

    private record Frame(BufferedImage image, long time) {}
    private record Shutter(int index, long time) {}
    private record Captured(Shutter shutter, Shot shot) {}

    private final List<Shot> shots = new ArrayList<>();
    private final Runnable changed;
    private final Timer clock = new Timer(35, event -> tick());
    private volatile Frame latest;
    private volatile CameraMode mode;
    private volatile Shutter shutter;
    private volatile Captured pending;
    private volatile boolean cameraRequested;
    private SwingWorker<Void, Void> worker;
    private CameraSettings settings = CameraSettings.DEFAULT;
    private int count = 4;
    private int delay = 3;
    private boolean series;
    private long flashUntil;
    private int revision;
    private String message = "Pilih jumlah foto dan jeda.";

    public PhotoSession(Runnable changed) {
        this.changed = changed;
    }

    public List<Shot> shots() { return List.copyOf(shots); }
    public int count() { return count; }
    public int delay() { return delay; }
    public int revision() { return revision; }
    public boolean ready() { return shots.size() == count; }
    public boolean counting() { return shutter != null; }
    public boolean cameraRequested() { return cameraRequested; }
    public boolean cameraClosing() { return worker != null && !cameraRequested; }
    public CameraMode cameraMode() { return mode; }
    public String message() { return message; }
    public boolean flashing() { return System.nanoTime() < flashUntil; }

    public BufferedImage live() {
        Frame frame = currentFrame(System.nanoTime());
        return frame == null ? null : frame.image();
    }

    public int secondsLeft() {
        Shutter shot = shutter;
        return shot != null ? Math.max(1, (int) Math.ceil((shot.time() - System.nanoTime()) / 1e9)) : 0;
    }

    public void setCount(int count) {
        if (shots.isEmpty() && !counting()) {
            this.count = count;
            revision++;
            changed.run();
        }
    }

    public void setDelay(int delay) {
        this.delay = delay;
    }

    public void setCameraSettings(CameraSettings settings) {
        if (worker == null) this.settings = settings;
    }

    public void toggleCamera() {
        if (worker != null) {
            stopCamera();
            return;
        }
        CameraSettings selected = settings;
        cameraRequested = true;
        message = "Menghubungkan kamera…";
        worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                try (Camera camera = Camera.open(selected)) {
                    receive(camera, selected.maxFps());
                }
                return null;
            }

            @Override
            protected void done() {
                boolean requested = cameraRequested;
                worker = null;
                cameraRequested = false;
                latest = null;
                mode = null;
                PhotoSession.this.cancel();
                pending = null;
                try {
                    get();
                    message = requested ? "Kamera terputus." : "Kamera dimatikan.";
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException error) {
                    message = requested
                        ? "Kamera tidak tersedia. Periksa koneksi, nomor kamera, dan driver."
                        : "Kamera dimatikan.";
                }
                clock.stop();
                changed.run();
            }
        };
        worker.execute();
        clock.start();
        changed.run();
    }

    private void receive(Camera camera, int limit) throws IOException {
        long lastGood = System.nanoTime();
        long measuredFrom = lastGood;
        long lastPreview = lastGood - PREVIEW_INTERVAL;
        long recentBucket = -1;
        int frames = 0;
        Shutter observed = null;
        MotionClip.Recorder motion = null;
        mode = new CameraMode(camera.width(), camera.height(), 0);
        while (cameraRequested) {
            boolean available = camera.read();
            long now = System.nanoTime();
            if (!available) {
                if (now - lastGood > STALE) throw new IOException("Kamera berhenti mengirim gambar.");
                LockSupport.parkNanos(2_000_000L);
                continue;
            }
            lastGood = now;
            if (!cameraRequested) break;

            Shutter current = shutter;
            if (current != observed) {
                observed = current;
                motion = current == null ? null : new MotionClip.Recorder(current.time(), limit);
            }
            if (motion != null) {
                if (now >= observed.time()) {
                    Shot shot = new Shot(camera.image(0, true), motion.finish());
                    if (cameraRequested && observed == shutter) pending = new Captured(observed, shot);
                    motion = null;
                } else if (motion.due(now)) {
                    motion.add(now, camera.motionFrame());
                }
            }

            if (now - lastPreview >= PREVIEW_INTERVAL) {
                latest = new Frame(camera.image(1000, false), now);
                lastPreview = now;
            }
            long elapsed = now - measuredFrom;
            long bucket = elapsed * limit / 1_000_000_000L;
            if (bucket != recentBucket) {
                frames++;
                recentBucket = bucket;
            }
            if (elapsed >= 1_000_000_000L) {
                int fps = (int) Math.min(limit, Math.round(frames * 1e9 / elapsed));
                mode = new CameraMode(camera.width(), camera.height(), fps);
                measuredFrom = now;
                recentBucket = -1;
                frames = 0;
            }
        }
    }

    public void stopCamera() {
        if (worker == null) return;
        cameraRequested = false;
        latest = null;
        mode = null;
        cancel();
        message = "Menutup kamera…";
        clock.stop();
        changed.run();
    }

    public void startSeries() {
        if (!counting() && !ready() && live() != null) {
            series = true;
            startShot(shots.size(), System.nanoTime());
            changed.run();
        }
    }

    public void retake(int index) {
        if (!counting() && live() != null && index >= 0 && index < shots.size()) {
            series = false;
            startShot(index, System.nanoTime());
            changed.run();
        }
    }

    public void cancelCountdown() {
        cancel();
        message = "Hitung mundur dihentikan.";
        changed.run();
    }

    public void addImports(List<BufferedImage> images) {
        if (counting() || shots.size() + images.size() > count) {
            throw new IllegalStateException("Slot foto tidak mencukupi.");
        }
        for (BufferedImage image : images) {
            shots.add(new Shot(image, List.of()));
        }
        revision++;
        message = ready() ? "Sesi lengkap. Lanjutkan untuk memilih bingkai." : "Foto berhasil ditambahkan.";
        changed.run();
    }

    public void clear() {
        cancel();
        shots.clear();
        revision++;
        message = "Sesi baru siap.";
        changed.run();
    }

    private void startShot(int index, long now) {
        shutter = new Shutter(index, now + delay * 1_000_000_000L);
        message = "Bersiap untuk foto " + (index + 1) + " dari " + count + ".";
    }

    private void cancel() {
        shutter = null;
        pending = null;
        series = false;
    }

    private Frame currentFrame(long now) {
        Frame frame = latest;
        return cameraRequested && frame != null && now - frame.time() < STALE ? frame : null;
    }

    private void tick() {
        long now = System.nanoTime();
        Frame frame = currentFrame(now);
        if (frame != null && message.equals("Menghubungkan kamera…")) {
            message = "Kamera siap. Tekan Ambil foto untuk mulai.";
        }
        Captured captured = pending;
        if (captured != null && captured.shutter() == shutter) {
            pending = null;
            finishShot(captured, now);
        } else if (counting() && frame == null) {
            cancel();
            message = "Sesi terhenti karena kamera tidak mengirim gambar.";
        }
        changed.run();
    }

    private void finishShot(Captured captured, long now) {
        int index = captured.shutter().index();
        if (index == shots.size()) {
            shots.add(captured.shot());
        } else {
            shots.set(index, captured.shot());
        }
        revision++;
        flashUntil = now + 130_000_000L;
        if (series && !ready()) {
            startShot(shots.size(), now);
        } else {
            cancel();
            message = ready() ? "Sesi lengkap. Lanjutkan untuk memilih bingkai." : "Foto diperbarui.";
        }
    }

    @Override
    public void close() {
        stopCamera();
    }
}
