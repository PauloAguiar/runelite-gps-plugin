package gps;

import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;

/**
 * Draws the route's walked line in the scene, joining the edges of each colour into one shape that is
 * filled once. The colours are translucent, so whatever is painted twice shows: drawn edge by edge, the
 * overlapping round caps leave a dot on every tile, and the arrowheads a darker triangle.
 */
final class RouteLine {
    static final double ARROW_SIZE = 12;
    // Flat ends: where the colour changes, both stretches end on the same tile and round caps would overlap.
    private static final BasicStroke LINE_STROKE = new BasicStroke(5, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND);
    private static final BasicStroke GLOW_STROKE = new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    // The flowing highlight on the drawn line: a train of small ripples travelling towards the
    // destination — one every WAVE_SPACING steps, each fading over WAVE_HALF_WIDTH steps to either
    // side, moving at WAVE_TILES_PER_SECOND.
    private static final double WAVE_TILES_PER_SECOND = 20;
    private static final double WAVE_SPACING = 60;
    private static final double WAVE_HALF_WIDTH = 4;
    // A ripple fades by stacking this many strokes, each reaching less far from its centre.
    private static final int WAVE_LAYERS = 4;

    private final Graphics2D graphics;
    private final double waveOffset;
    private final List<Point2D> points = new ArrayList<>();
    private final Path2D arrowHeads = new Path2D.Double();
    private Color color;
    private boolean glow;
    private int firstStep;

    RouteLine(Graphics2D graphics, long timeMillis) {
        this.graphics = graphics;
        waveOffset = (timeMillis % 600_000L) / 1000.0 * WAVE_TILES_PER_SECOND % WAVE_SPACING;
    }

    /** Adds the edge arriving at the given step. Edges come in route order, with a {@link #flush} after the last. */
    void add(int step, Point2D from, Point2D to, Color color, boolean arrowHead, boolean glow) {
        if (points.isEmpty() || !points.get(points.size() - 1).equals(from) || !color.equals(this.color) || glow != this.glow) {
            flush();
            this.color = color;
            this.glow = glow;
            firstStep = step - 1;
            points.add(from);
        }
        points.add(to);
        if (arrowHead) arrowHeads.append(ArrowHead.shape(from.getX(), from.getY(), to.getX(), to.getY(), ARROW_SIZE), false);
    }

    /** Draws the edges added since the last change of colour or gap in the route. */
    void flush() {
        if (points.isEmpty()) return;
        var outline = new Path2D.Double(LINE_STROKE.createStrokedShape(section(0, points.size() - 1)));
        outline.setWindingRule(Path2D.WIND_NON_ZERO);
        outline.append(arrowHeads, false);
        graphics.setColor(color);
        graphics.fill(outline);
        if (glow) drawRipples();
        points.clear();
        arrowHeads.reset();
    }

    private void drawRipples() {
        // A subtly brighter core: only a mild step towards white, as opaque at a ripple's centre as the
        // path colour itself, so it reads as a sheen rather than a flash.
        double layerOpacity = 1 - Math.pow(1 - color.getAlpha() / 255.0, 1.0 / WAVE_LAYERS);
        graphics.setColor(new Color(sheen(color.getRed()), sheen(color.getGreen()), sheen(color.getBlue()),
            (int) Math.round(255 * layerOpacity)));
        graphics.setStroke(GLOW_STROKE);
        int last = points.size() - 1;
        double centre = (waveOffset - firstStep) % WAVE_SPACING - WAVE_SPACING;
        for (; centre < last + WAVE_HALF_WIDTH; centre += WAVE_SPACING) {
            for (int layer = 1; layer <= WAVE_LAYERS; layer++) {
                double reach = WAVE_HALF_WIDTH * layer / WAVE_LAYERS;
                double from = Math.max(0, centre - reach), to = Math.min(last, centre + reach);
                if (from < to) graphics.draw(section(from, to));
            }
        }
    }

    private static int sheen(int channel) { return channel + (int) ((255 - channel) * 0.18); }

    /** The part of the stretch between two positions, counted in steps from its first point. */
    private Path2D section(double from, double to) {
        var section = new Path2D.Double();
        Point2D start = pointAt(from), end = pointAt(to);
        section.moveTo(start.getX(), start.getY());
        for (int i = (int) from + 1; i < to; i++) section.lineTo(points.get(i).getX(), points.get(i).getY());
        section.lineTo(end.getX(), end.getY());
        return section;
    }

    private Point2D pointAt(double position) {
        int index = (int) position;
        Point2D point = points.get(index);
        if (index == position) return point;
        Point2D next = points.get(index + 1);
        double fraction = position - index;
        return new Point2D.Double(point.getX() + (next.getX() - point.getX()) * fraction,
            point.getY() + (next.getY() - point.getY()) * fraction);
    }
}
