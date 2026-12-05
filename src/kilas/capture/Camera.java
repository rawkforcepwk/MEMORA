package kilas.capture;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.util.Locale;
import nu.pattern.OpenCV;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.MatOfInt;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.videoio.VideoCapture;
import org.opencv.videoio.VideoWriter;
import org.opencv.videoio.Videoio;

/** Opens a Windows camera. All methods run on the capture worker. */
final class Camera implements AutoCloseable {
    static final int MOTION_MAX_EDGE = 1920;

    private final VideoCapture capture;
    private final Mat frame = new Mat();
    private final Mat scaled = new Mat();
    private final Mat flipped = new Mat();
    private final MatOfByte jpeg = new MatOfByte();
    private final MatOfInt jpegOptions = new MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 78);
    private boolean bufferedFrame;

    private Camera(VideoCapture capture) {
        this.capture = capture;
    }

    static Camera open(CameraSettings settings) throws IOException {
        try {
            OpenCV.loadLocally();
        } catch (RuntimeException | LinkageError error) {
            throw new IOException("Driver kamera gagal dimuat.", error);
        }

        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("win");
        Camera camera = new Camera(new VideoCapture());
        boolean opened = false;
        try {
            for (int driver : settings.backend().drivers(windows)) {
                if (!camera.capture.open(settings.index(), driver)) continue;
                opened = camera.tryRead(settings, driver == Videoio.CAP_DSHOW && settings.maxFps() > 30);
                if (opened) return camera;
            }
        } finally {
            if (!opened) camera.close();
        }
        throw new IOException("Kamera tidak tersedia. Periksa koneksi, nomor kamera, dan driver.");
    }

    private boolean tryRead(CameraSettings settings, boolean mjpeg) {
        int driver = (int) capture.get(Videoio.CAP_PROP_BACKEND);
        if (applyAndRead(settings, mjpeg)) return true;
        capture.release();
        if (mjpeg && capture.open(settings.index(), driver) && applyAndRead(settings, false)) return true;
        capture.release();
        if (capture.open(settings.index(), driver) && newFrame()) return true;
        capture.release();
        return false;
    }

    private boolean applyAndRead(CameraSettings settings, boolean mjpeg) {
        try {
            configure(settings, mjpeg);
            return newFrame();
        } catch (RuntimeException incompatibleMode) {
            return false;
        }
    }

    private boolean newFrame() {
        bufferedFrame = read();
        return bufferedFrame;
    }

    private void configure(CameraSettings settings, boolean mjpeg) {
        var resolution = settings.resolution();
        if (resolution == CameraSettings.Resolution.AUTO
                && capture.get(Videoio.CAP_PROP_FRAME_HEIGHT) < CameraSettings.Resolution.FULL_HD.height) {
            resolution = CameraSettings.Resolution.FULL_HD;
        }
        if (resolution != CameraSettings.Resolution.AUTO) {
            capture.set(Videoio.CAP_PROP_FRAME_WIDTH, resolution.width);
            capture.set(Videoio.CAP_PROP_FRAME_HEIGHT, resolution.height);
        }
        capture.set(Videoio.CAP_PROP_FPS, settings.maxFps());
        if (mjpeg) {
            // MJPEG can keep higher modes within the bandwidth of USB webcams.
            capture.set(Videoio.CAP_PROP_FOURCC, VideoWriter.fourcc('M', 'J', 'P', 'G'));
        }
    }

    boolean read() {
        if (bufferedFrame) {
            bufferedFrame = false;
            return true;
        }
        if (!capture.read(frame) || frame.empty()) return false;
        if (frame.type() == CvType.CV_8UC4) {
            Imgproc.cvtColor(frame, frame, Imgproc.COLOR_BGRA2BGR);
        }
        return frame.type() == CvType.CV_8UC1 || frame.type() == CvType.CV_8UC3;
    }

    int width() { return frame.cols(); }
    int height() { return frame.rows(); }

    BufferedImage image(int maxEdge, boolean mirror) {
        Mat pixels = fitted(maxEdge, mirror);
        int type = pixels.channels() == 1 ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_3BYTE_BGR;
        BufferedImage image = new BufferedImage(pixels.cols(), pixels.rows(), type);
        byte[] data = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
        if (pixels.get(0, 0, data) != data.length) {
            throw new IllegalStateException("Frame kamera tidak lengkap.");
        }
        return image;
    }

    byte[] motionFrame() {
        if (!Imgcodecs.imencode(".jpg", fitted(MOTION_MAX_EDGE, true), jpeg, jpegOptions)) {
            throw new IllegalStateException("Cuplikan kamera tidak dapat dikompresi.");
        }
        return jpeg.toArray();
    }

    private Mat fitted(int maxEdge, boolean mirror) {
        Mat pixels = frame;
        int edge = Math.max(frame.cols(), frame.rows());
        if (maxEdge > 0 && edge > maxEdge) {
            double scale = maxEdge / (double) edge;
            Imgproc.resize(frame, scaled, new Size(Math.max(1, Math.round(frame.cols() * scale)),
                Math.max(1, Math.round(frame.rows() * scale))), 0, 0, Imgproc.INTER_AREA);
            pixels = scaled;
        }
        if (!mirror) return pixels;
        Core.flip(pixels, flipped, 1);
        return flipped;
    }

    @Override
    public void close() {
        try {
            capture.release();
        } finally {
            frame.release();
            scaled.release();
            flipped.release();
            jpeg.release();
            jpegOptions.release();
        }
    }
}
