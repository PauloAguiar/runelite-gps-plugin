package gps;

import java.awt.*;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import net.runelite.api.*;
import net.runelite.api.Point;
import net.runelite.api.events.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.*;
import net.runelite.client.ui.*;
import net.runelite.client.util.*;

/**
 * The right-click menu entries (plan step L22, out of the plugin class): "Set GPS Target" on a
 * shift-clicked tile and on the world map, "Clear Path" on the path, the map, the minimap, the
 * floating-map controls and the directions overlay, "Dismiss Arrival" on the overlay's lingering
 * "Arrived!" panel, and "Find closest" on a world-map icon whose kind GPS knows. A click hands
 * the pick to the plugin.
 */
@RequiredArgsConstructor final class MapMenu {
    static final String CLEAR = "Clear";
    static final String DISMISS = "Dismiss";
    static final String ARRIVAL = ColorUtil.wrapWithColorTag("Arrival", JagexColors.MENU_TARGET);
    static final String PATH = ColorUtil.wrapWithColorTag("Path", JagexColors.MENU_TARGET);
    static final String SET = "Set";
    static final String FIND_CLOSEST = "Find closest";
    static final String FLASH_ICONS = "Flash icons";
    static final String TARGET = ColorUtil.wrapWithColorTag("GPS Target", JagexColors.MENU_TARGET);

    private final Client client;
    private final WorldMapProjection worldMap;
    private final MinimapClip minimapClip;
    private final ShortestPathPlugin plugin;
    // Where the menu opened: a world-map pick resolves against it, not the current mouse position.
    private Point lastMenuOpenedPoint;

    void onMenuOpened() { lastMenuOpenedPoint = client.getMouseCanvasPosition(); }

    void onMenuEntryAdded(MenuEntryAdded event) {
        addDirectionsEntry(event);
        if (client.isKeyPressed(KeyCode.KC_SHIFT) && event.getType() == MenuAction.WALK.getId()) {
            addTarget(event, 1);
            if (plugin.hasPathTargets()) {
                int selectedTile = selectedWorldPoint();
                for (var pathStep : plugin.getDisplayPath()) {
                    if (pathStep.getPackedPosition() == selectedTile) {
                        addClear(event, 1);
                        break;
                    }
                }
            }
        }

        Point mouse = client.getMouseCanvasPosition();
        Widget map = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
        if (map != null) {
            if (map.getBounds().contains(mouse.getX(), mouse.getY())) {
                addTarget(event, 0);
                if (plugin.hasPathTargets()) addClear(event, 0);
            }
            if (event.getOption().equals(FLASH_ICONS) && plugin.getPathfinderConfig().hasDestination(simplify(event.getTarget())))
                addMenuEntry(event, FIND_CLOSEST, event.getTarget(), 1, entry -> plugin.findClosest(simplify(entry.getTarget())));
        }

        Shape minimap = minimapClip.area();
        if (minimap != null && plugin.hasPathTargets()) {
            if (minimap.contains(mouse.getX(), mouse.getY())) addClear(event, 0);
            String option = Text.removeTags(event.getOption());
            if ("Floating World Map".equals(option) || "Close Floating panel".equals(option)) addClear(event, 1);
        }
    }

    private void addTarget(MenuEntryAdded event, int position) {
        addMenuEntry(event, SET, TARGET, position, entry -> plugin.pinTarget(selectedWorldPoint()));
    }

    private void addClear(MenuEntryAdded event, int position) {
        addMenuEntry(event, CLEAR, PATH, position, entry -> plugin.clearPinnedTarget());
    }

    /**
     * The directions overlay's own entry, on a plain right-click anywhere on the panel (RuneLite's
     * built-in overlay menu needs shift): "Clear Path" while a route is shown or being found,
     * "Dismiss Arrival" while the "Arrived!" panel lingers. The renderer zeroes the bounds of an
     * overlay that drew nothing, so a hidden panel never matches.
     */
    void addDirectionsEntry(MenuEntryAdded event) {
        RouteDirectionsOverlay directions = plugin.routeDirectionsOverlay();
        Point mouse = client.getMouseCanvasPosition();
        if (directions == null || !directions.getBounds().contains(mouse.getX(), mouse.getY())) return;
        if (directions.isArrivalShowing()) addMenuEntry(event, DISMISS, ARRIVAL, 0, entry -> {
            directions.dismissArrival();
            plugin.clearPinnedTarget();
        });
        else if (plugin.hasPathTargets()) addClear(event, 0);
    }

    /** The tile under the menu: the selected scene tile, or the world-map tile where the menu opened. */
    private int selectedWorldPoint() {
        if (client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER) == null) {
            var tile = client.getTopLevelWorldView().getSelectedSceneTile();
            return tile == null ? WorldPointUtil.UNDEFINED : WorldPointUtil.fromLocalInstance(client, tile.getLocalLocation());
        }
        Point mouse = client.isMenuOpen() ? lastMenuOpenedPoint : client.getMouseCanvasPosition();
        return mouse == null ? WorldPointUtil.UNDEFINED : worldMap.worldPointAt(mouse.getX(), mouse.getY());
    }

    private void addMenuEntry(MenuEntryAdded event, String option, String target, int position, Consumer<MenuEntry> action) {
        for (MenuEntry entry : client.getMenu().getMenuEntries())
            if (option.equals(entry.getOption()) && target.equals(entry.getTarget())) return;
        client.getMenu().createMenuEntry(position).setOption(option).setTarget(target).setParam0(event.getActionParam0())
            .setParam1(event.getActionParam1()).setIdentifier(event.getIdentifier()).setType(MenuAction.RUNELITE)
            .onClick(action);
    }

    /** A world-map icon's menu target as a destination key: tags off, lower case, words joined by underscores. */
    static String simplify(String text) {
        return Text.removeTags(text).toLowerCase().replaceAll("[^a-zA-Z ]", "").replace(" ", "_").replace("__", "_");
    }
}
