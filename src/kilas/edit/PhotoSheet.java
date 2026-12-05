package kilas.edit;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.List;

public final class PhotoSheet {
    record Slot(int x, int y, int width, int height) {}

    public record Placement(int x, int y, int zoom, int angle, boolean flipX, boolean flipY) {}

    public static final Placement DEFAULT = new Placement(0, 0, 100, 0, false, false);

    private PhotoSheet() {}

    public enum Layout {
        STRIP("Strip 3 foto", 640, 1290,
            new Slot(40, 40, 560, 352), new Slot(40, 412, 560, 352), new Slot(40, 784, 560, 352)),
        GRID("Grid 4 foto", 1220, 918,
            new Slot(40, 40, 560, 352), new Slot(620, 40, 560, 352),
            new Slot(40, 412, 560, 352), new Slot(620, 412, 560, 352)),
        STORY("Cerita 5 foto", 896, 1280,
            new Slot(40, 82, 816, 420), new Slot(40, 524, 396, 296), new Slot(460, 524, 396, 296),
            new Slot(40, 842, 396, 296), new Slot(460, 842, 396, 296));

        public final String label;
        public final int count;
        public final int width;
        public final int height;
        private final Slot[] slots;

        Layout(String label, int width, int height, Slot... slots) {
            this.label = label;
            this.width = width;
            this.height = height;
            this.slots = slots;
            this.count = slots.length;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Theme {
        LAVENDER("Lavender", 0xE8DEFA, 0xD9CCE9, 0x38264C, 0x8A65BA),
        CREAM("Krem", 0xFAEDD8, 0xEFDFC5, 0x523824, 0xA35736),
        INK("Tinta", 0x292334, 0x443B54, 0xEBE0FB, 0xC1AADC);

        public final String label;
        public final Color paper;
        public final Color placeholder;
        public final Color ink;
        private final Color accent;

        Theme(String label, int paper, int placeholder, int ink, int accent) {
            this.label = label;
            this.paper = new Color(paper);
            this.placeholder = new Color(placeholder);
            this.ink = new Color(ink);
            this.accent = new Color(accent);
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Filter {
        ORIGINAL("Asli"), MONO("Hitam putih"), SEPIA("Sepia"),
        WARM("Hangat"), COOL("Dingin"), BRIGHT("Cerah");

        public final String label;

        Filter(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public static BufferedImage render(List<BufferedImage> photos, Layout layout, Theme theme) {
        return render(photos, layout, theme, List.of(), List.of(), 0);
    }

    public static BufferedImage render(List<BufferedImage> photos, Layout layout, Theme theme,
                                       List<Placement> placements, List<Filter> filters, int maxEdge) {
        return compose(photos, layout, theme, null, placements, filters, maxEdge);
    }

    static BufferedImage render(List<BufferedImage> photos, CustomFrame frame, List<Placement> placements,
                                List<Filter> filters, int maxEdge) {
        return compose(photos, null, Theme.INK, frame, placements, filters, maxEdge);
    }

    private static BufferedImage compose(List<BufferedImage> photos, Layout layout, Theme theme, CustomFrame frame,
                                         List<Placement> placements, List<Filter> filters, int maxEdge) {
        int nativeWidth = frame == null ? layout.width : frame.artwork().getWidth();
        int nativeHeight = frame == null ? layout.height : frame.artwork().getHeight();
        double scale = maxEdge <= 0 ? 1 : Math.min(1, (double) maxEdge / Math.max(nativeWidth, nativeHeight));
        int width = Math.max(1, (int) Math.round(nativeWidth * scale));
        int height = Math.max(1, (int) Math.round(nativeHeight * scale));
        int type = frame == null ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB;
        BufferedImage sheet = new BufferedImage(width, height, type);
        Graphics2D g = sheet.createGraphics();
        try {
            configure(g);
            if (frame == null) {
                g.setColor(theme.paper);
                g.fillRect(0, 0, width, height);
            }
            List<Slot> slots = frame == null ? List.of(layout.slots) : frame.slots();
            for (int index = 0; index < slots.size(); index++) {
                Slot slot = slots.get(index);
                int x = (int) Math.round(slot.x * (double) width / nativeWidth);
                int y = (int) Math.round(slot.y * (double) height / nativeHeight);
                int right = (int) Math.round((slot.x + slot.width) * (double) width / nativeWidth);
                int bottom = (int) Math.round((slot.y + slot.height) * (double) height / nativeHeight);
                int w = right - x;
                int h = bottom - y;
                if (w == 0 || h == 0) {
                    continue;
                }
                g.setColor(theme.placeholder);
                g.fillRect(x, y, w, h);
                BufferedImage image = index < photos.size() ? photos.get(index) : null;
                if (image == null) {
                    g.setColor(theme.ink);
                    g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(1, (int) (41 * scale))));
                    drawCentered(g, "0" + (index + 1), x + w / 2, y + h / 2 + g.getFont().getSize() / 3);
                } else {
                    Placement placement = index < placements.size() ? placements.get(index) : DEFAULT;
                    Filter filter = index < filters.size() ? filters.get(index) : Filter.ORIGINAL;
                    paintPhoto(g, image, x, y, w, h, placement, filter);
                }
            }
            if (frame == null) {
                g.scale((double) width / nativeWidth, (double) height / nativeHeight);
                paintPaper(g, layout, theme);
            } else {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                BufferedImage mask = frame.interiorMask();
                if (mask != null) {
                    g.setComposite(AlphaComposite.DstIn);
                    g.drawImage(mask, 0, 0, width, height, null);
                    g.setComposite(AlphaComposite.SrcOver);
                }
                g.drawImage(frame.artwork(), 0, 0, width, height, null);
            }
        } finally {
            g.dispose();
        }
        return sheet;
    }

    public static Rectangle2D.Double slotBounds(Layout layout, int index) {
        return slotBounds(layout.slots[index], layout.width, layout.height);
    }

    static Rectangle2D.Double slotBounds(Slot slot, int width, int height) {
        return new Rectangle2D.Double((double) slot.x / width, (double) slot.y / height,
            (double) slot.width / width, (double) slot.height / height);
    }

    public static BufferedImage template(Layout layout) {
        BufferedImage image = new BufferedImage(layout.width, layout.height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(0xf3eee7));
            graphics.fillRect(0, 0, layout.width, layout.height);
            graphics.setComposite(AlphaComposite.Clear);
            for (Slot slot : layout.slots) {
                graphics.fillRect(slot.x, slot.y, slot.width, slot.height);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    public static int slotAt(Layout layout, double x, double y) {
        for (int index = 0; index < layout.count; index++) {
            if (slotBounds(layout, index).contains(x, y)) {
                return index;
            }
        }
        return -1;
    }

    public static BufferedImage single(BufferedImage image, Placement placement, Filter filter, int width, int height) {
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            configure(g);
            g.setColor(new Color(0x17131E));
            g.fillRect(0, 0, width, height);
            paintPhoto(g, image, 0, 0, width, height, placement, filter);
        } finally {
            g.dispose();
        }
        return canvas;
    }

    private static void paintPhoto(Graphics2D g, BufferedImage image, int x, int y, int w, int h,
                                   Placement placement, Filter filter) {
        if (filter == Filter.ORIGINAL) {
            paintPlaced(g, image, x, y, w, h, placement);
            return;
        }
        BufferedImage layer = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D layerGraphics = layer.createGraphics();
        try {
            paintPlaced(layerGraphics, image, 0, 0, w, h, placement);
        } finally {
            layerGraphics.dispose();
        }
        int[] pixels = ((DataBufferInt) layer.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = filter(pixels[i], filter);
        }
        g.drawImage(layer, x, y, null);
    }

    private static void paintPlaced(Graphics2D g, BufferedImage image, int x, int y, int w, int h, Placement p) {
        double fit = Math.max((double) w / image.getWidth(), (double) h / image.getHeight());
        double scale = fit * p.zoom / 100.0;
        AffineTransform transform = AffineTransform.getTranslateInstance(
            x + w * (0.5 + p.x / 100.0), y + h * (0.5 + p.y / 100.0));
        transform.rotate(Math.toRadians(p.angle));
        transform.scale(p.flipX ? -scale : scale, p.flipY ? -scale : scale);
        transform.translate(-image.getWidth() / 2.0, -image.getHeight() / 2.0);
        Graphics2D area = (Graphics2D) g.create();
        try {
            area.clipRect(x, y, w, h);
            area.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            area.drawImage(image, transform, null);
        } finally {
            area.dispose();
        }
    }

    private static int filter(int argb, Filter filter) {
        int r = (argb >>> 16) & 255;
        int g = (argb >>> 8) & 255;
        int b = argb & 255;
        int alpha = argb & 0xFF000000;
        return switch (filter) {
            case MONO -> {
                int gray = (r * 2126 + g * 7152 + b * 722 + 5000) / 10000;
                yield alpha | rgb(gray, gray, gray);
            }
            case SEPIA -> alpha | rgb((393 * r + 769 * g + 189 * b) / 1000,
                (349 * r + 686 * g + 168 * b) / 1000, (272 * r + 534 * g + 131 * b) / 1000);
            case WARM -> alpha | rgb(r + 19, g + 8, b - 12);
            case COOL -> alpha | rgb(r - 10, g + 5, b + 19);
            case BRIGHT -> alpha | rgb(r + 28, g + 28, b + 28);
            case ORIGINAL -> argb;
        };
    }

    private static int rgb(int red, int green, int blue) {
        return (channel(red) << 16) | (channel(green) << 8) | channel(blue);
    }

    private static int channel(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static void configure(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    private static void paintPaper(Graphics2D g, Layout layout, Theme theme) {
        int center = layout.width / 2;
        int footer = layout.height - 78;
        g.setColor(theme.ink);
        g.setFont(new Font(Font.SERIF, Font.BOLD, 53));
        drawCentered(g, "MEMORA", center, footer + 7);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 17));
        drawCentered(g, "P H O T O B O O T H", center, footer + 37);

        g.setColor(theme.accent);
        for (int x : new int[]{60, layout.width - 60}) {
            if (theme == Theme.LAVENDER) {
                g.fillPolygon(new int[]{x, x + 5, x + 15, x + 5, x, x - 5, x - 15, x - 5},
                    new int[]{footer - 15, footer - 5, footer, footer + 5,
                        footer + 15, footer + 5, footer, footer - 5}, 8);
            } else if (theme == Theme.CREAM) {
                g.drawOval(x - 11, footer - 11, 22, 22);
                g.drawOval(x - 7, footer - 7, 14, 14);
            } else {
                g.fillRect(x - 12, footer - 2, 24, 4);
                g.fillRect(x - 2, footer - 12, 4, 24);
            }
        }
        if (layout == Layout.STORY) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
            drawCentered(g, "L I M A   M O M E N", center, 54);
            g.drawLine(40, 48, center - 132, 48);
            g.drawLine(center + 132, 48, layout.width - 40, 48);
        }
    }

    private static void drawCentered(Graphics2D g, String text, int centerX, int baseline) {
        g.drawString(text, centerX - g.getFontMetrics().stringWidth(text) / 2, baseline);
    }
}
