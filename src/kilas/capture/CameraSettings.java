package kilas.capture;

import java.util.Objects;
import org.opencv.videoio.Videoio;

public record CameraSettings(int index, Backend backend, Resolution resolution, int maxFps) {
    public static final int MAX_FPS = 120;
    public static final int DEVICE_SLOTS = 16;
    public static final CameraSettings DEFAULT = new CameraSettings(0, Backend.AUTO, Resolution.AUTO, MAX_FPS);

    public CameraSettings {
        Objects.requireNonNull(backend);
        Objects.requireNonNull(resolution);
        if (index < 0 || index >= DEVICE_SLOTS || maxFps < 1 || maxFps > MAX_FPS) {
            throw new IllegalArgumentException("Pilihan kamera atau FPS tidak valid.");
        }
    }

    public enum Backend {
        AUTO("Otomatis"), DIRECT_SHOW("DirectShow"), MEDIA_FOUNDATION("Media Foundation");

        private final String label;

        Backend(String label) {
            this.label = label;
        }

        int[] drivers(boolean windows) {
            return switch (this) {
                case AUTO -> windows ? new int[]{Videoio.CAP_DSHOW, Videoio.CAP_MSMF} : new int[]{Videoio.CAP_ANY};
                case DIRECT_SHOW -> new int[]{Videoio.CAP_DSHOW};
                case MEDIA_FOUNDATION -> new int[]{Videoio.CAP_MSMF};
            };
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Resolution {
        AUTO("Otomatis", 0, 0), HD("720p", 1280, 720), FULL_HD("1080p", 1920, 1080),
        ULTRA_HD("4K UHD", 3840, 2160);

        private final String label;
        final int width;
        final int height;

        Resolution(String label, int width, int height) {
            this.label = label;
            this.width = width;
            this.height = height;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
