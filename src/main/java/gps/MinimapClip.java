package gps;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.gameval.*;
import net.runelite.api.widgets.Widget;
import net.runelite.client.game.*;

/**
 * The minimap's clip shape (plan step L13, out of the plugin class): the outline of the fixed or
 * resizable mask sprite, positioned where the minimap widget sits, cached until the widget moves
 * or changes size; an ellipse over the widget bounds when the sprite is not loaded yet. The
 * minimap overlay clips to it and the map menu tests the mouse against it.
 */
@RequiredArgsConstructor final class MinimapClip {
    private final Client client;
    private final SpriteManager spriteManager;

    private Shape mask;
    private int spriteId;
    private Rectangle bounds;

    /** The clip shape, or null while the minimap is hidden. */
    Shape area() {
        Widget widget = drawWidget();
        if (widget == null || widget.isHidden()) {
            mask = null;
            return null;
        }
        Rectangle current = widget.getBounds();
        int sprite = client.isResized() ? SpriteID.RESIZE_MAP_MASK : SpriteID.FIXED_MAP_MASK;
        if (sprite != spriteId || !current.equals(bounds)) {
            spriteId = sprite;
            bounds = current;
            mask = null;
        }
        if (mask == null) {
            BufferedImage image = spriteManager.getSprite(sprite, 0);
            if (image == null) return new Ellipse2D.Double(current.x, current.y, current.width, current.height);
            mask = polygonOf(image, current.x, current.y);
        }
        return mask;
    }

    private Widget drawWidget() {
        if (client.isResized()) {
            if (client.getVarbitValue(VarbitID.RESIZABLE_STONE_ARRANGEMENT) == 1)
                return client.getWidget(InterfaceID.ToplevelPreEoc.MINIMAP);
            return client.getWidget(InterfaceID.ToplevelOsrsStretch.MINIMAP);
        }
        return client.getWidget(InterfaceID.Toplevel.MINIMAP);
    }

    /**
     * The outline of a mask sprite's non-background region: the corner pixel is the background;
     * each row contributes its left edge (appended) and right edge (prepended), so the points run
     * down one side and back up the other. Offset to the widget's screen position.
     */
    static Polygon polygonOf(BufferedImage image, int offsetX, int offsetY) {
        int background = image.getRGB(0, 0);
        Deque<Point> points = new ArrayDeque<>();
        for (int y = 0; y < image.getHeight(); y++) {
            boolean wasInside = false;
            for (int x = 0; x < image.getWidth(); x++) {
                boolean inside = image.getRGB(x, y) != background;
                if (inside && !wasInside) points.addLast(new Point(x, y));
                if ((!inside || x == image.getWidth() - 1) && wasInside) points.addFirst(new Point(x, y));
                wasInside = inside;
            }
        }
        var polygon = new Polygon();
        for (var point : points) polygon.addPoint(point.x + offsetX, point.y + offsetY);
        return polygon;
    }
}
