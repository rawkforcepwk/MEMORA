package kilas.gallery;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.ImageIO;

public final class GalleryStore {
    public record Entry(Path photo, Instant addedAt) {}

    public record Page(List<Entry> entries, int index, boolean hasNext) {}

    private GalleryStore() {}

    public static Path publish(Path photo) throws IOException {
        Path folder = directory();
        Files.createDirectories(folder);
        String name = String.format(Locale.ROOT, "%013d-%s.png", Instant.now().toEpochMilli(), UUID.randomUUID());
        Path destination = folder.resolve(name);
        Path temporary = Files.createTempFile(folder, ".memora-", ".tmp");
        try {
            Files.copy(photo, temporary, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, destination);
            }
            return destination;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static Page page(int requestedIndex, int pageSize) throws IOException {
        Path folder = directory();
        if (Files.notExists(folder)) return new Page(List.of(), 0, false);
        List<Path> files;
        try (var items = Files.list(folder)) {
            files = items.filter(GalleryStore::isEntry).sorted(Comparator.reverseOrder()).toList();
        }
        int lastIndex = Math.max(0, (files.size() - 1) / pageSize);
        int index = Math.min(Math.max(0, requestedIndex), lastIndex);
        int start = index * pageSize;
        List<Entry> entries = files.subList(start, Math.min(start + pageSize, files.size())).stream()
            .map(file -> new Entry(file, Instant.ofEpochMilli(Long.parseLong(file.getFileName().toString().substring(0, 13)))))
            .toList();
        return new Page(entries, index, index < lastIndex);
    }

    public static BufferedImage preview(Entry entry, int maxEdge) throws IOException {
        Path photo = resolveEntry(entry);
        try (var input = ImageIO.createImageInputStream(photo.toFile())) {
            if (input == null) throw new IOException("Foto tidak dapat dibaca.");
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Format foto galeri tidak valid.");
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int maxSource = Math.max(reader.getWidth(0), reader.getHeight(0));
                var parameters = reader.getDefaultReadParam();
                int sample = Math.max(1, maxSource / maxEdge);
                parameters.setSourceSubsampling(sample, sample, 0, 0);
                return fit(reader.read(0, parameters), maxEdge);
            } finally {
                reader.dispose();
            }
        }
    }

    public static void remove(Entry entry) throws IOException {
        Files.delete(resolveEntry(entry));
    }

    private static Path directory() {
        String appData = System.getenv("LOCALAPPDATA");
        Path root = appData == null || appData.isBlank()
            ? Path.of(System.getProperty("user.home"), ".memora")
            : Path.of(appData, "MEMORA");
        return root.resolve("gallery").toAbsolutePath().normalize();
    }

    private static Path resolveEntry(Entry entry) throws IOException {
        Path photo = entry.photo().toAbsolutePath().normalize();
        if (!directory().equals(photo.getParent()) || !isEntry(photo)) throw new IOException("Foto galeri tidak tersedia.");
        return photo;
    }

    private static boolean isEntry(Path file) {
        return file.getFileName().toString().matches("[0-9]{13}-[0-9a-f-]{36}\\.png")
            && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS);
    }

    private static BufferedImage fit(BufferedImage source, int maxEdge) {
        double scale = Math.min(1, maxEdge / (double) Math.max(source.getWidth(), source.getHeight()));
        if (scale == 1) return source;
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = output.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return output;
    }
}
