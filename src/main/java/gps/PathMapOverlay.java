package gps;

import com.google.inject.*;
import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import net.runelite.api.*;
import net.runelite.api.Point;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.*;
import net.runelite.client.ui.overlay.*;
import gps.pathfinder.*;

import static gps.WorldPointUtil.distanceBetween;
import static gps.WorldPointUtil.unpackWorldX;
import static gps.WorldPointUtil.unpackWorldY;

public class PathMapOverlay extends Overlay {
    private final Client client;
    private final ShortestPathPlugin plugin;

    @Inject private PathMapOverlay(Client client, ShortestPathPlugin plugin) {
        this.client = client;
        this.plugin = plugin;
        setPosition(OverlayPosition.DYNAMIC);
        setPriority(Overlay.PRIORITY_LOW);
        setLayer(OverlayLayer.MANUAL);
        drawAfterLayer(InterfaceID.Worldmap.MAP_CONTAINER);
    }

    @Override public Dimension render(Graphics2D graphics) {
        if (!plugin.display().drawMap) return null;

        WorldMapProjection.View map = plugin.worldMap().view();
        if (map == null) return null;
        graphics.setClip(getWorldMapClipArea(map.bounds));

        if (plugin.hasPathTargets()) {
            List<PathStep> path = plugin.getDisplayPath();
            graphics.setColor(plugin.getPathColor());
            drawArrowPath(graphics, map, path, plugin.getDisplaySailingEdges());
            for (int target : plugin.getPathTargets()) {
                if (!path.isEmpty() && target != path.get(path.size() - 1).getPackedPosition()) {
                    Rectangle tile = map.tileBounds(target);
                    Point cursor = client.getMouseCanvasPosition();
                    Color targetColour = plugin.display().colourPathCalculating;
                    graphics.setColor(cursor != null && tile.contains(cursor.getX(), cursor.getY()) ? targetColour.darker() : targetColour);
                    graphics.fill(tile);
                }
            }
        }

        return null;
    }

    /**
     * Draws the path as a directed polyline: consecutive same-direction walking steps are compressed
     * into one straight segment, each segment ends in a small arrowhead showing travel direction, and
     * teleport/transport jumps are dashed. (Arrowhead technique adapted from Quest Helper's
     * DirectionArrow, see {@link ArrowHead}.)
     */
    private void drawArrowPath(Graphics2D graphics, WorldMapProjection.View map, List<PathStep> path, Set<Integer> sailingEdges) {
        Stroke walkStroke = new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        Stroke jumpStroke = new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{9}, 0);

        int i = 0;
        while (i < path.size() - 1) {
            int from = path.get(i).getPackedPosition();
            int next = path.get(i + 1).getPackedPosition();

            if (distanceBetween(from, next) > 1) {
                // Sailing leg: draw the actual sea track (bounded Dijkstra over the shipped
                // ocean, cached per leg) as a solid line; anything else — and any sailing leg
                // whose track cannot be computed — stays the dashed jump hint.
                // sailingEdges holds DEPARTURE indexes (RouteOption.sailingJumpDepartures
                // owns the arrival->departure arithmetic, pinned by its unit test).
                int[] track = sailingEdges.contains(i) ? SailingSea.seaPath(from, next) : null;
                if (track != null) {
                    // Sea legs draw in their own (configurable) colour: amber reads over both
                    // the ocean and the cyan walking path, then the path colour is restored
                    // for the legs that follow.
                    Color pathColour = graphics.getColor();
                    graphics.setColor(plugin.getSailingPathColor());
                    for (int s = 0; s < track.length - 1; s++)
                        drawMapSegment(graphics, map, track[s], track[s + 1], walkStroke);
                    graphics.setColor(pathColour);
                }
                else drawMapSegment(graphics, map, from, next, jumpStroke);
                i++;
                continue;
            }

            // Extend the straight walking run while the direction stays the same.
            int dx = unpackWorldX(next) - unpackWorldX(from);
            int dy = unpackWorldY(next) - unpackWorldY(from);
            int j = i + 1;
            while (j < path.size() - 1) {
                int a = path.get(j).getPackedPosition();
                int b = path.get(j + 1).getPackedPosition();
                if (distanceBetween(a, b) > 1 || unpackWorldX(b) - unpackWorldX(a) != dx || unpackWorldY(b) - unpackWorldY(a) != dy)
                    break;
                j++;
            }
            drawMapSegment(graphics, map, from, path.get(j).getPackedPosition(), walkStroke);
            i = j;
        }
    }

    private void drawMapSegment(Graphics2D graphics, WorldMapProjection.View map, int from, int to, Stroke stroke) {
        int x1 = map.pixelX(from), y1 = map.pixelY(from);
        int x2 = map.pixelX(to), y2 = map.pixelY(to);
        graphics.setStroke(stroke);
        graphics.drawLine(x1, y1, x2, y2);
        // Skip the head on segments too short to fit it (e.g. zoomed far out).
        if (Math.hypot(x2 - x1, y2 - y1) >= 10) ArrowHead.draw(graphics, x1, y1, x2, y2, 7);
    }

    private Area getWorldMapClipArea(Rectangle baseRectangle) {
        Widget overview = client.getWidget(InterfaceID.Worldmap.OVERVIEW_CONTAINER);
        Widget surfaceSelector = client.getWidget(InterfaceID.Worldmap.MAPLIST_BOX_GRAPHIC0);

        var clipArea = new Area(baseRectangle);

        if (overview != null && !overview.isHidden()) clipArea.subtract(new Area(overview.getBounds()));

        if (surfaceSelector != null && !surfaceSelector.isHidden())
            clipArea.subtract(new Area(surfaceSelector.getBounds()));

        return clipArea;
    }
}
