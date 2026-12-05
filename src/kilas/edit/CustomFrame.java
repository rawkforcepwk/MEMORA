package kilas.edit;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;
import kilas.edit.PhotoSheet.Slot;

public final class CustomFrame {
    private static final int MAX_EDGE = 4096;
    private static final int MAX_PIXELS = 8_500_000;
    private static final int ALPHA_THRESHOLD = 96;

    private final String name;
    private final BufferedImage artwork;
    private final List<Slot> slots;
    private final BufferedImage interiorMask;

    private CustomFrame(String name, BufferedImage artwork, List<Slot> slots, BufferedImage interiorMask) {
        this.name = name;
        this.artwork = artwork;
        this.slots = List.copyOf(slots);
        this.interiorMask = interiorMask;
    }

    public String name() { return name; }
    public BufferedImage preview(int maxEdge) { return preview(List.of(), maxEdge); }

    public BufferedImage preview(List<BufferedImage> photos, int maxEdge) {
        return PhotoSheet.render(photos, this, List.of(), List.of(), maxEdge);
    }

    BufferedImage artwork() { return artwork; }
    List<Slot> slots() { return slots; }
    BufferedImage interiorMask() { return interiorMask; }

    public static CustomFrame read(Path file, int expectedSlots) throws IOException {
        BufferedImage artwork = readPng(file);
        if (!artwork.getColorModel().hasAlpha()) {
            throw new IOException("PNG harus memiliki area transparan untuk setiap foto.");
        }
        BitSet exterior = new BitSet();
        List<Slot> slots = findSlots(artwork, expectedSlots, exterior);
        BufferedImage mask = overlapsExterior(slots, artwork.getWidth(), exterior)
            ? interiorMask(artwork.getWidth(), artwork.getHeight(), exterior) : null;
        return new CustomFrame(file.getFileName().toString(), artwork, slots, mask);
    }

    private static BufferedImage readPng(Path file) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
            if (input == null) throw new IOException("File bingkai tidak dapat dibaca.");
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Pilih gambar PNG yang valid.");
            var reader = readers.next();
            try {
                if (!reader.getFormatName().equalsIgnoreCase("PNG")) {
                    throw new IOException("Bingkai harus berupa file PNG.");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_EDGE || height > MAX_EDGE
                        || (long) width * height > MAX_PIXELS) {
                    throw new IOException("Ukuran bingkai maksimal 4.096 piksel per sisi dan 8,5 megapiksel.");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    private static List<Slot> findSlots(BufferedImage artwork, int expectedSlots, BitSet exterior)
            throws IOException {
        int width = artwork.getWidth();
        int height = artwork.getHeight();
        int[] pixels = artwork.getRGB(0, 0, width, height, null, 0, width);
        int[] queue = new int[pixels.length];
        BitSet seen = new BitSet(pixels.length);
        List<Slot> slots = new ArrayList<>(expectedSlots);
        for (int index = 0; index < pixels.length; index++) {
            if (seen.get(index) || (pixels[index] >>> 24) > ALPHA_THRESHOLD) continue;

            int end = enqueue(index, 0, pixels, seen, queue);
            int left = width;
            int top = height;
            int right = 0;
            int bottom = 0;
            for (int start = 0; start < end; start++) {
                int point = queue[start];
                int x = point % width;
                int y = point / width;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = Math.max(bottom, y);
                if (x > 0) end = enqueue(point - 1, end, pixels, seen, queue);
                if (x + 1 < width) end = enqueue(point + 1, end, pixels, seen, queue);
                if (y > 0) end = enqueue(point - width, end, pixels, seen, queue);
                if (y + 1 < height) end = enqueue(point + width, end, pixels, seen, queue);
            }
            boolean touchesEdge = left == 0 || top == 0 || right == width - 1 || bottom == height - 1;
            int slotWidth = right - left + 1;
            int slotHeight = bottom - top + 1;
            if (touchesEdge) {
                for (int point = 0; point < end; point++) exterior.set(queue[point]);
            } else if (slotWidth >= 16 && slotHeight >= 16 && end >= 256) {
                slots.add(new Slot(left, top, slotWidth, slotHeight));
                if (slots.size() > expectedSlots) throw wrongSlotCount(expectedSlots);
            }
        }
        if (slots.size() != expectedSlots) throw wrongSlotCount(expectedSlots);
        validateSlots(slots);
        slots.sort(Comparator.comparingInt(Slot::y).thenComparingInt(Slot::x));
        return slots;
    }

    private static boolean overlapsExterior(List<Slot> slots, int width, BitSet exterior) {
        if (exterior.isEmpty()) return false;
        for (Slot slot : slots) {
            for (int y = slot.y(); y < slot.y() + slot.height(); y++) {
                int start = y * width + slot.x();
                int next = exterior.nextSetBit(start);
                if (next >= 0 && next < start + slot.width()) return true;
            }
        }
        return false;
    }

    private static BufferedImage interiorMask(int width, int height, BitSet exterior) {
        BufferedImage mask = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) mask.getRaster().getDataBuffer()).getData();
        Arrays.fill(pixels, 0xFFFFFFFF);
        for (int index = exterior.nextSetBit(0); index >= 0; index = exterior.nextSetBit(index + 1)) {
            pixels[index] = 0;
        }
        return mask;
    }

    private static int enqueue(int point, int end, int[] pixels, BitSet seen, int[] queue) {
        if (seen.get(point) || (pixels[point] >>> 24) > ALPHA_THRESHOLD) return end;
        seen.set(point);
        queue[end] = point;
        return end + 1;
    }

    private static void validateSlots(List<Slot> slots) throws IOException {
        for (int first = 0; first < slots.size(); first++) {
            Slot a = slots.get(first);
            for (int second = first + 1; second < slots.size(); second++) {
                Slot b = slots.get(second);
                boolean overlap = a.x() < b.x() + b.width() && b.x() < a.x() + a.width()
                    && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
                if (overlap) throw new IOException("Kotak pembatas area foto tidak boleh saling bertumpuk.");
            }
        }
    }

    private static IOException wrongSlotCount(int slotCount) {
        return new IOException("PNG harus mempunyai " + slotCount
            + " area foto transparan yang terpisah dari tepi gambar.");
    }
}
