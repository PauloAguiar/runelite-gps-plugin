package gps;

import com.google.inject.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import net.runelite.api.*;
import net.runelite.api.Point;
import net.runelite.api.gameval.*;
import net.runelite.client.ui.*;
import net.runelite.client.ui.overlay.*;
import gps.pathfinder.*;
import gps.transport.*;

public class PathMapTooltipOverlay extends Overlay {
    private static final int TOOLTIP_OFFSET_HEIGHT = 25;
    private static final int TOOLTIP_OFFSET_WIDTH = 15;
    private static final int TOOLTIP_PADDING_HEIGHT = 1;
    private static final int TOOLTIP_PADDING_WIDTH = 2;
    private static final int TOOLTIP_TEXT_OFFSET_HEIGHT = -2;

    private final Client client;
    private final ShortestPathPlugin plugin;

    @Inject private PathMapTooltipOverlay(Client client, ShortestPathPlugin plugin) {
        this.client = client;
        this.plugin = plugin;
        setPosition(OverlayPosition.DYNAMIC);
        setPriority(Overlay.PRIORITY_HIGHEST);
        setLayer(OverlayLayer.MANUAL);
        drawAfterInterface(InterfaceID.WORLDMAP);
    }

    @Override public Dimension render(Graphics2D graphics) {
        if (!plugin.display().drawMap) return null;
        WorldMapProjection.View map = plugin.worldMap().view();
        if (map == null) return null;

        if (plugin.hasPathTargets()) {
            List<PathStep> path = plugin.getDisplayPath();
            Point cursorPos = client.getMouseCanvasPosition();
            for (int i = 0; i < path.size(); i++) {
                if (drawTooltip(graphics, map, cursorPos, path.get(i).getPackedPosition(), path, i)) return null;
            }
            for (int target : plugin.getPathTargets()) {
                if (!path.isEmpty() && target != path.get(path.size() - 1).getPackedPosition())
                    drawTooltip(graphics, map, cursorPos, target, path, -1);
            }
        }

        return null;
    }

    private boolean drawTooltip(Graphics2D graphics, WorldMapProjection.View map, Point cursorPos, int point, List<PathStep> path, int pathIndex) {
        Rectangle tile = map.tileBounds(point);
        if (cursorPos == null || !tile.contains(cursorPos.getX(), cursorPos.getY())) return false;

        List<String> rows = new ArrayList<>(Arrays.asList("GPS route:", pathIndex < 0 ? "Unused target" : ("Step " + (pathIndex + 1) + " of " + path.size())));
        PathStep nextStep = EdgeTransports.nextStep(path, pathIndex);
        if (nextStep != null && nextStep.getPackedPosition() != WorldPointUtil.UNDEFINED) {
            PathStep currentStep = path.get(pathIndex);
            for (var transport : plugin.transportsForEdge(currentStep, nextStep)) {
                if (transport.getDisplayInfo() != null && !transport.getDisplayInfo().isEmpty()) {
                    String displayInfo = transport.getDisplayInfo();
                    // Check if this transport goes to POH - if so, look ahead to find the exit
                    // transport
                    String pohExitInfo = PlayerOwnedHouse.exitInfo(nextStep.getPackedPosition(), path, pathIndex, plugin::transportsForEdge);
                    if (pohExitInfo != null) displayInfo = displayInfo + " (Exit: " + pohExitInfo + ")";
                    rows.add(displayInfo);
                    break;
                }
            }
        }

        graphics.setFont(FontManager.getRunescapeFont());
        FontMetrics fm = graphics.getFontMetrics();
        int tooltipHeight = fm.getHeight();
        int tooltipWidth = rows.stream().mapToInt(fm::stringWidth).max().orElse(0);
        int clippedHeight = tooltipHeight * rows.size() + TOOLTIP_PADDING_HEIGHT * 2;
        int clippedWidth = tooltipWidth + TOOLTIP_PADDING_WIDTH * 2;

        Rectangle worldMapBounds = map.bounds;
        int worldMapRightBoundary = worldMapBounds.width + worldMapBounds.x;
        int worldMapBottomBoundary = worldMapBounds.height + worldMapBounds.y;

        int drawPointX = map.pixelX(point) + TOOLTIP_OFFSET_WIDTH;
        int drawPointY = map.pixelY(point);
        if (drawPointX + clippedWidth > worldMapRightBoundary) drawPointX = worldMapRightBoundary - clippedWidth;
        if (drawPointY + clippedHeight > worldMapBottomBoundary) drawPointY -= clippedHeight;
        drawPointY += TOOLTIP_OFFSET_HEIGHT;

        int tooltipRectX = drawPointX - TOOLTIP_PADDING_WIDTH;
        int tooltipRectY = drawPointY - TOOLTIP_PADDING_HEIGHT;

        graphics.setColor(JagexColors.TOOLTIP_BACKGROUND);
        graphics.fillRect(tooltipRectX, tooltipRectY, clippedWidth, clippedHeight);

        graphics.setColor(JagexColors.TOOLTIP_BORDER);
        graphics.drawRect(tooltipRectX, tooltipRectY, clippedWidth, clippedHeight);

        graphics.setColor(JagexColors.TOOLTIP_TEXT);
        for (int i = 0; i < rows.size(); i++)
            graphics.drawString(rows.get(i), drawPointX, drawPointY + TOOLTIP_TEXT_OFFSET_HEIGHT + (i + 1) * tooltipHeight);

        return true;
    }
}
