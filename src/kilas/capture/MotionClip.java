package kilas.capture;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

final class MotionClip extends AbstractList<BufferedImage> {
    static final long DURATION = 2_000_000_000L;
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final int MAX_FRAMES = CameraSettings.MAX_FPS * 2;

    private record Sample(long time, byte[] jpeg) {}
    private record Decoded(int index, BufferedImage image) {}

    private final List<Sample> frames;
    private final long start;
    private volatile Decoded decoded;

    private MotionClip(List<Sample> frames, long start) {
        this.frames = List.copyOf(frames);
        this.start = start;
    }

    @Override
    public BufferedImage get(int index) {
        Decoded current = decoded;
        if (current != null && current.index() == index) return current.image();
        var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(frames.get(index).jpeg()))) {
            reader.setInput(input, true, true);
            BufferedImage image = reader.read(0);
            decoded = new Decoded(index, image);
            return image;
        } catch (IOException error) {
            throw new UncheckedIOException("Cuplikan kamera tidak dapat dibaca.", error);
        } finally {
            reader.dispose();
        }
    }

    @Override
    public int size() {
        return frames.size();
    }

    BufferedImage nearest(double fraction) {
        long time = start + Math.round(fraction * DURATION);
        int first = 0;
        int next = size();
        while (first < next) {
            int mid = (first + next) >>> 1;
            if (frames.get(mid).time() < time) first = mid + 1;
            else next = mid;
        }
        if (first == 0) return get(0);
        if (first == size()) return get(first - 1);
        return get(time - frames.get(first - 1).time() <= frames.get(first).time() - time ? first - 1 : first);
    }

    static final class Recorder {
        private final long start;
        private final int capFps;
        private final List<Sample> frames = new ArrayList<>();
        private int bytes;
        private int stride = 1;
        private int lastBucket = -1;

        Recorder(long shutter, int capFps) {
            this.start = shutter - DURATION;
            this.capFps = capFps;
        }

        boolean due(long now) {
            if (now < start || now - start >= DURATION || frames.size() == MAX_FRAMES) return false;
            int bucket = bucket(now);
            return bucket > lastBucket && bucket % stride == 0;
        }

        private int bucket(long time) {
            return (int) ((time - start) * capFps / 1_000_000_000L);
        }

        void add(long now, byte[] jpeg) {
            if (jpeg.length > MAX_BYTES) return;
            lastBucket = bucket(now);
            frames.add(new Sample(now, jpeg));
            bytes += jpeg.length;
            while (bytes > MAX_BYTES) {
                stride *= 2;
                // Thin in chronological order to retain coverage across the whole pre-roll.
                for (int i = frames.size() - 1; i > 0; i--) {
                    if (i % 2 != 0) bytes -= frames.remove(i).jpeg().length;
                }
            }
        }

        MotionClip finish() {
            return new MotionClip(frames, start);
        }
    }
}
