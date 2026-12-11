package gps;

import java.awt.*;
import lombok.RequiredArgsConstructor;
import net.runelite.api.*;
import net.runelite.api.Point;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.*;
import net.runelite.api.worldmap.*;

/**
 * World map projection (plan step L13, out of the plugin class): world points to the map
 * widget's screen pixels, from the map's zoom, centre and bounds, and a screen pixel back to the
 * world point it shows (the shift-click "Set GPS Target" on the world map). Client thread and
 * render thread both read the live widget; no widget means no projection.
 */
@RequiredArgsConstructor final class WorldMapProjection {
    private final Client client;

    /** One coordinate system for an entire overlay frame, even when the player pans or zooms. */
    View view() {
        Widget map = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
        if (map == null) return null;
        WorldMap worldMap = client.getWorldMap();
        return new View(map.getBounds(), worldMap.getWorldMapPosition(), worldMap.getWorldMapZoom());
    }

    /** The world point under a screen pixel, or UNDEFINED when the map is not open. */
    int worldPointAt(int pixelX, int pixelY) {
        View view = view();
        if (view == null || pixelX == Integer.MIN_VALUE || pixelY == Integer.MIN_VALUE) return WorldPointUtil.UNDEFINED;
        return WorldPointUtil.dxdy(view.center,
            (int) ((pixelX - view.pixelX(view.center)) / view.zoom),
            (int) ((view.pixelY(view.center) - pixelY) / view.zoom));
    }

    static final class View {
        final Rectangle bounds;
        private final float zoom;
        private final int center, west, south, halfTile;

        View(Rectangle bounds, Point position, float zoom) {
            this.bounds = bounds;
            this.zoom = zoom;
            center = WorldPointUtil.packWorldPoint(position.getX(), position.getY(), 0);
            west = position.getX() - (int) Math.ceil(bounds.getWidth() / zoom) / 2;
            south = position.getY() - (int) Math.ceil(bounds.getHeight() / zoom) / 2 - 1;
            halfTile = (int) (zoom - Math.ceil(zoom / 2));
        }

        int pixelX(int point) { return bounds.x + (int) ((WorldPointUtil.unpackWorldX(point) - west) * zoom) + halfTile; }

        int pixelY(int point) {
            return bounds.y + bounds.height - (int) ((WorldPointUtil.unpackWorldY(point) - south) * zoom) + halfTile;
        }

        Rectangle tileBounds(int point) {
            int next = WorldPointUtil.dxdy(point, 1, -1);
            int x = pixelX(point), y = pixelY(point);
            int width = pixelX(next) - x, height = pixelY(next) - y;
            return new Rectangle(x - width / 2, y - height / 2, width, height);
        }
    }
}
