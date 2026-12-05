package kilas.export;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import kilas.capture.PhotoSession.Shot;
import kilas.edit.PhotoSheet;
import nu.pattern.OpenCV;
import org.jcodec.api.awt.AWTSequenceEncoder;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.model.Rational;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Size;
import org.opencv.videoio.VideoCapture;
import org.opencv.videoio.VideoWriter;
import org.opencv.videoio.Videoio;

final class MotionVideo {
    record Format(int width, int height, int fps) {
        String label() { return width + " × " + height + " · " + fps + " fps"; }
    }

    static Format format(List<Shot> shots) {
        var sample = shots.stream().filter(shot -> !shot.clip().isEmpty()).findFirst();
        if (sample.isEmpty()) return null;
        BufferedImage image = sample.get().atFraction(0);
        int fps = (int) Math.round(shots.stream().mapToDouble(Shot::clipFps).max().orElse(1));
        return new Format(even(image.getWidth()), even(image.getHeight()), Math.max(1, Math.min(120, fps)));
    }

    static void write(Path file, List<Shot> shots, PhotoSheet.Filter filter, Format format,
                      IntConsumer progress) throws IOException {
        int framesPerShot = 2 * format.fps();
        int total = framesPerShot * shots.size();
        IntFunction<BufferedImage> frame = index -> {
            Shot shot = shots.get(index / framesPerShot);
            BufferedImage image = shot.atFraction((index % framesPerShot) / (double) framesPerShot);
            return filter == PhotoSheet.Filter.ORIGINAL ? image
                : PhotoSheet.single(image, PhotoSheet.DEFAULT, filter, image.getWidth(), image.getHeight());
        };
        if (writeNative(file, format, total, frame, progress)) return;
        Files.deleteIfExists(file);
        try (var stream = NIOUtils.writableChannel(file.toFile())) {
            var writer = new AWTSequenceEncoder(stream, Rational.R(format.fps(), 1));
            for (int index = 0; index < total; index++) {
                writer.encodeImage(MediaExport.fit(frame.apply(index), format.width(), format.height()));
                progress.accept(70 + 29 * (index + 1) / total);
            }
            writer.finish();
        }
    }

    private static boolean writeNative(Path file, Format format, int total,
                                       IntFunction<BufferedImage> frame, IntConsumer progress) throws IOException {
        try {
            OpenCV.loadLocally();
            var writer = new VideoWriter();
            try {
                if (!writer.open(file.toString(), Videoio.CAP_MSMF, VideoWriter.fourcc('a', 'v', 'c', '1'),
                        format.fps(), new Size(format.width(), format.height()), true)) return false;
                writeFrames(writer, format, total, frame, progress);
            } finally {
                writer.release();
            }
            if (!Files.exists(file) || Files.size(file) == 0) return false;
            var reader = new VideoCapture(file.toString(), Videoio.CAP_MSMF);
            try {
                return reader.isOpened()
                    && Math.abs(reader.get(Videoio.CAP_PROP_FPS) - format.fps()) < 1
                    && Math.abs(reader.get(Videoio.CAP_PROP_FRAME_COUNT) - total) <= 1;
            } finally {
                reader.release();
            }
        } catch (LinkageError | RuntimeException nativeError) {
            System.err.println("Menggunakan encoder Java MEMORA: " + nativeError.getMessage());
            return false;
        }
    }

    private static void writeFrames(VideoWriter writer, Format format, int total,
                                    IntFunction<BufferedImage> frame, IntConsumer progress) {
        var canvas = new BufferedImage(format.width(), format.height(), BufferedImage.TYPE_3BYTE_BGR);
        var matrix = new Mat(format.height(), format.width(), CvType.CV_8UC3);
        byte[] pixels = ((DataBufferByte) canvas.getRaster().getDataBuffer()).getData();
        Graphics2D graphics = canvas.createGraphics();
        try {
            for (int index = 0; index < total; index++) {
                MediaExport.drawFit(graphics, frame.apply(index), format.width(), format.height());
                matrix.put(0, 0, pixels);
                writer.write(matrix);
                progress.accept(70 + 29 * (index + 1) / total);
            }
        } finally {
            graphics.dispose();
            matrix.release();
        }
    }

    private static int even(int pixels) {
        return Math.max(2, pixels - pixels % 2);
    }
}
