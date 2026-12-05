package kilas.edit;

import java.awt.Dimension;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import kilas.capture.PhotoSession.Shot;
import kilas.edit.PhotoSheet.Filter;
import kilas.edit.PhotoSheet.Layout;
import kilas.edit.PhotoSheet.Placement;
import kilas.edit.PhotoSheet.Theme;

public final class SessionEdit {
    private List<Shot> shots;
    private final List<Placement> placements;
    private final List<Filter> filters;
    private CustomFrame customFrame;
    public final Layout layout;
    public Theme theme = Theme.LAVENDER;
    public Filter videoFilter = Filter.ORIGINAL;
    public double timelapseSpeed = 1;

    public SessionEdit(List<Shot> shots) {
        this.shots = List.copyOf(shots);
        layout = switch (shots.size()) {
            case 3 -> Layout.STRIP;
            case 4 -> Layout.GRID;
            case 5 -> Layout.STORY;
            default -> throw new IllegalArgumentException("Jumlah foto harus 3, 4, atau 5.");
        };
        placements = new ArrayList<>(Collections.nCopies(shots.size(), PhotoSheet.DEFAULT));
        filters = new ArrayList<>(Collections.nCopies(shots.size(), Filter.ORIGINAL));
    }

    public List<Shot> shots() { return shots; }
    public List<Placement> placements() { return List.copyOf(placements); }
    public List<Filter> filters() { return List.copyOf(filters); }
    public Placement placement(int slot) { return placements.get(slot); }
    public Filter filter(int slot) { return filters.get(slot); }
    public int holdMillis() { return (int) (600 / timelapseSpeed); }

    public Dimension timelapseSize(int maxEdge) {
        BufferedImage source = shots.get(0).still();
        double scale = Math.min(1, maxEdge / (double) Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(2, (int) (source.getWidth() * scale) & ~1);
        int height = Math.max(2, (int) (source.getHeight() * scale) & ~1);
        return new Dimension(width, height);
    }

    public String frameName() {
        return customFrame == null ? theme.toString() : customFrame.name();
    }

    public void useTheme(Theme selected) {
        theme = selected;
        customFrame = null;
    }

    public void useCustomFrame(CustomFrame frame) {
        if (frame.slots().size() != layout.count) throw new IllegalArgumentException("Jumlah slot tidak sesuai.");
        customFrame = frame;
    }

    public BufferedImage render(List<BufferedImage> photos, List<Filter> colorFilters, int maxEdge) {
        if (customFrame == null) {
            return PhotoSheet.render(photos, layout, theme, placements, colorFilters, maxEdge);
        }
        return PhotoSheet.render(photos, customFrame, placements, colorFilters, maxEdge);
    }

    public Rectangle2D.Double slotBounds(int index) {
        if (customFrame == null) return PhotoSheet.slotBounds(layout, index);
        var image = customFrame.artwork();
        return PhotoSheet.slotBounds(customFrame.slots().get(index), image.getWidth(), image.getHeight());
    }

    public int slotAt(double x, double y) {
        for (int index = 0; index < layout.count; index++) {
            if (slotBounds(index).contains(x, y)) return index;
        }
        return -1;
    }

    public void updateShots(List<Shot> photos) {
        if (photos.size() != shots.size()) throw new IllegalArgumentException("Jumlah slot berubah.");
        shots = List.copyOf(photos);
    }

    public void place(int index, Placement placement) {
        placements.set(index, placement);
    }

    public void filter(int index, Filter filter) {
        filters.set(index, filter);
    }

    public void filterAll(Filter filter) {
        Collections.fill(filters, filter);
    }
}
