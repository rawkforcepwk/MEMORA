package kilas.export;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.FileImageOutputStream;
import org.jcodec.api.awt.AWTSequenceEncoder;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.Rational;

public final class MediaExport {
    private static final int GIF_MAX_EDGE = 900;
    private static final String GIF_METADATA = "javax_imageio_gif_image_1.0";

    private MediaExport() {}

    public static List<Path> write(Path directory, BufferedImage photo, int gifFrames,
            IntFunction<BufferedImage> gifFrame, List<BufferedImage> timelapseFrames,
            int holdMillis, IntConsumer progress) throws IOException {
        if (gifFrames < 1 || timelapseFrames.isEmpty() || holdMillis < 1) {
            throw new IllegalArgumentException("Animasi membutuhkan foto dan durasi yang valid.");
        }

        List<Path> outputs = List.of(directory.resolve("memora-foto.png"),
            directory.resolve("memora-video-frame.gif"), directory.resolve("memora-timelapse.mp4"));
        List<Path> created = new ArrayList<>(outputs.size());
        try {
            try (OutputStream png = Files.newOutputStream(outputs.get(0), StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE)) {
                created.add(outputs.get(0));
                if (!ImageIO.write(photo, "png", png)) {
                    throw new IOException("Encoder PNG tidak tersedia.");
                }
            }
            progress.accept(15);

            Path gif = Files.createFile(outputs.get(1));
            created.add(gif);
            writeGif(gif, gifFrames, gifFrame, progress);

            Path video = Files.createFile(outputs.get(2));
            created.add(video);
            writeVideo(video, timelapseFrames, holdMillis, progress);
            progress.accept(100);
            return outputs;
        } catch (IOException | RuntimeException error) {
            for (Path path : created) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException cleanupError) {
                    error.addSuppressed(cleanupError);
                }
            }
            throw error;
        }
    }

    private static void writeGif(Path path, int frameCount, IntFunction<BufferedImage> frameAt,
            IntConsumer progress) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("gif");
        if (!writers.hasNext()) {
            throw new IOException("Encoder GIF tidak tersedia.");
        }
        ImageWriter writer = writers.next();
        try (FileImageOutputStream output = new FileImageOutputStream(path.toFile())) {
            writer.setOutput(output);
            writer.prepareWriteSequence(null);
            ImageWriteParam settings = writer.getDefaultWriteParam();
            BufferedImage first = frameAt.apply(0);
            double scale = Math.min(1, (double) GIF_MAX_EDGE / Math.max(first.getWidth(), first.getHeight()));
            int width = Math.max(1, (int) Math.round(first.getWidth() * scale));
            int height = Math.max(1, (int) Math.round(first.getHeight() * scale));
            for (int index = 0; index < frameCount; index++) {
                BufferedImage source = index == 0 ? first : frameAt.apply(index);
                BufferedImage image = fit(source, width, height);
                IIOMetadata metadata = writer.getDefaultImageMetadata(
                    ImageTypeSpecifier.createFromRenderedImage(image), settings);
                var root = (IIOMetadataNode) metadata.getAsTree(GIF_METADATA);
                var control = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
                int end = Math.round(200f * (index + 1) / frameCount);
                int start = Math.round(200f * index / frameCount);
                control.setAttribute("delayTime", Integer.toString(Math.max(1, end - start)));
                control.setAttribute("disposalMethod", "none");
                if (index == 0) {
                    IIOMetadataNode extensions = new IIOMetadataNode("ApplicationExtensions");
                    IIOMetadataNode loop = new IIOMetadataNode("ApplicationExtension");
                    loop.setAttribute("applicationID", "NETSCAPE");
                    loop.setAttribute("authenticationCode", "2.0");
                    loop.setUserObject(new byte[]{1, 0, 0});
                    extensions.appendChild(loop);
                    root.appendChild(extensions);
                }
                metadata.setFromTree(GIF_METADATA, root);
                writer.writeToSequence(new IIOImage(image, null, metadata), settings);
                progress.accept(15 + 55 * (index + 1) / frameCount);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    private static void writeVideo(Path path, List<BufferedImage> frames, int holdMillis,
            IntConsumer progress) throws IOException {
        try (SeekableByteChannel stream = NIOUtils.writableChannel(path.toFile())) {
            var encoder = new AWTSequenceEncoder(stream, Rational.R(1000, holdMillis));
            int index = 0;
            for (BufferedImage frame : frames) {
                encoder.encodeImage(fit(frame, frame.getWidth(), frame.getHeight()));
                progress.accept(70 + 28 * ++index / frames.size());
            }
            encoder.finish();
        }
    }

    static BufferedImage fit(BufferedImage source, int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D graphics = image.createGraphics();
        try {
            drawFit(graphics, source, width, height);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    static void drawFit(Graphics2D graphics, BufferedImage source, int width, int height) {
        double scale = Math.min((double) width / source.getWidth(), (double) height / source.getHeight());
        int scaledWidth = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int scaledHeight = Math.max(1, (int) Math.round(source.getHeight() * scale));
        graphics.setColor(Color.BLACK);
        graphics.fillRect(0, 0, width, height);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, (width - scaledWidth) / 2, (height - scaledHeight) / 2,
            scaledWidth, scaledHeight, null);
    }
}
