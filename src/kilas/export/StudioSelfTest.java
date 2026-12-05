package kilas.export;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import kilas.capture.PhotoSession.Shot;
import kilas.edit.PhotoSheet;
import kilas.edit.SessionEdit;
import org.jcodec.api.FrameGrab;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.containers.mp4.demuxer.MP4Demuxer;

public final class StudioSelfTest {
    public static void run() throws Exception {
        List<BufferedImage> motion = new ArrayList<>();
        BufferedImage before = image(Color.RED);
        BufferedImage after = image(Color.BLUE);
        for (int frame = 0; frame < 240; frame++) {
            motion.add(frame < 120 ? before : after);
        }
        SessionEdit edit = new SessionEdit(List.of(
            new Shot(image(Color.RED), motion),
            new Shot(image(Color.GREEN), List.of()),
            new Shot(image(Color.BLUE), List.of())));
        require(edit.layout == PhotoSheet.Layout.STRIP, "Pilihan layout sesi");
        edit.theme = PhotoSheet.Theme.CREAM;
        edit.filter(1, PhotoSheet.Filter.MONO);
        var reported = new ArrayList<Integer>();
        try (SessionOutput result = SessionOutput.create(edit, reported::add)) {
            List<Path> files = result.files();
            require(files.size() == 4 && reported.get(reported.size() - 1) == 100, "Jumlah berkas atau progres");
            checkPhoto(ImageIO.read(files.get(0).toFile()));
            checkGif(files.get(1));
            var first = FrameGrab.getFrameFromFile(files.get(2).toFile(), 0);
            var last = FrameGrab.getFrameFromFile(files.get(2).toFile(), 2);
            require(first.getCroppedWidth() == 160 && last.getCroppedHeight() == 100, "Resolusi timelapse mengikuti foto");
            try (var input = NIOUtils.readableChannel(files.get(3).toFile())) {
                var video = MP4Demuxer.createMP4Demuxer(input).getVideoTrack().getMeta();
                require(video.getTotalFrames() == 720 && Math.abs(video.getTotalDuration() - 6) < 0.1,
                    "Cuplikan 120 fps berdurasi dua detik per pose");
            }
            checkSave(result);
        }
        System.out.println("Self-test MEMORA lulus: foto, GIF, timelapse, cuplikan MP4 120 fps, dan salinan ekspor.");
    }

    private static BufferedImage image(Color color) {
        BufferedImage image = new BufferedImage(160, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, 160, 100);
        graphics.dispose();
        return image;
    }

    private static void checkPhoto(BufferedImage photo) {
        require(photo.getWidth() == 640 && photo.getHeight() == 1290, "Resolusi strip");
        Color second = new Color(photo.getRGB(320, 565));
        require(second.getRed() == second.getGreen() && second.getGreen() == second.getBlue(), "Filter per slot");
    }

    private static void checkGif(Path path) throws IOException {
        var reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (var input = ImageIO.createImageInputStream(path.toFile())) {
            reader.setInput(input);
            require(reader.getNumImages(true) == 50, "Jumlah frame GIF");
            BufferedImage first = reader.read(0);
            BufferedImage last = reader.read(49);
            int x = first.getWidth() / 2;
            int y = first.getHeight() / 7;
            require(first.getRGB(x, y) != last.getRGB(x, y), "Animasi di slot pertama");
        } finally {
            reader.dispose();
        }
    }

    private static void checkSave(SessionOutput result) throws IOException {
        Path folder = Files.createTempDirectory("kilas-self-test-");
        try {
            Path saved = result.saveInto(folder);
            for (Path file : result.files()) {
                Path copy = saved.resolve(file.getFileName());
                require(Files.mismatch(file, copy) == -1, "Salinan hasil ekspor");
                Files.delete(copy);
            }
            Files.delete(saved);
        } finally {
            Files.delete(folder);
        }
    }

    private static void require(boolean valid, String description) {
        if (!valid) throw new AssertionError(description);
    }
}
