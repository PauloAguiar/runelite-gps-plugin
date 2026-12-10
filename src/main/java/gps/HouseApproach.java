package gps;

import gps.transport.Transport;
import static gps.WorldPointUtil.*;
import java.util.*;
import net.runelite.api.*;
import net.runelite.api.coords.WorldArea;
import static net.runelite.api.CollisionDataFlag.*;

/** Walking distance to the accessible faces of furniture on the currently loaded house floor. */
public final class HouseApproach {
    private int tick = -1;
    private WorldView lastView;
    private int playerTile;
    private Map<Integer, Integer> distances = Map.of();

    /** A route generation can refresh several availability passes in a single game tick. */
    public Map<Integer, Integer> snapshot(Client client) {
        WorldView view = client.getTopLevelWorldView();
        if (view == null || !view.isInstance() || client.getLocalPlayer() == null) {
            lastView = null;
            return Map.of();
        }
        var position = client.getLocalPlayer().getLocalLocation();
        if (position == null) return Map.of();
        int at = packWorldPoint(position.getSceneX(), position.getSceneY(), view.getPlane());
        if (view != lastView || tick != client.getTickCount() || at != playerTile) {
            tick = client.getTickCount();
            lastView = view;
            playerTile = at;
            distances = capture(view, position);
        }
        return distances;
    }

    private static Map<Integer, Integer> capture(WorldView view, net.runelite.api.coords.LocalPoint player) {
        if (!PlayerOwnedHouse.isHouseScene(view) || view.getScene() == null) return Map.of();
        int plane = view.getPlane();
        Tile[][][] floors = view.getScene().getTiles();
        if (floors == null || plane < 0 || plane >= floors.length || floors[plane] == null) return Map.of();
        var maps = view.getCollisionMaps();
        if (maps == null || plane >= maps.length || maps[plane] == null) return Map.of();
        int[][] flags = maps[plane].getFlags();
        var steps = steps(view, flags, player.getSceneX(), player.getSceneY());
        if (steps.isEmpty()) return Map.of();
        Map<Integer, Integer> distances = new HashMap<>();
        Set<TileObject> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        SceneObjects.visitFloor(floors[plane], object -> {
            if (!seen.add(object) || object.getLocalLocation() == null) return;
            var pos = object.getLocalLocation();
            int x = pos.getSceneX(), y = pos.getSceneY(), maxX = x, maxY = y;
            if (object instanceof GameObject) {
                var game = (GameObject) object;
                var min = game.getSceneMinLocation();
                var max = game.getSceneMaxLocation();
                if (min != null && max != null) {
                    x = min.getX();
                    y = min.getY();
                    maxX = max.getX();
                    maxY = max.getY();
                }
            }
            int cost = toObject(steps, flags, x, y, maxX, maxY);
            if (cost < Integer.MAX_VALUE) distances.merge(object.getId(), cost, Math::min);
        });
        return Map.copyOf(distances);
    }

    static Map<Integer, Integer> steps(WorldView view, int[][] flags, int x, int y) {
        if (!inBounds(flags, x, y)) return Map.of();
        int plane = view.getPlane();
        int width = view.getSizeX(), height = view.getSizeY();
        int baseX = view.getBaseX(), baseY = view.getBaseY();
        return RouteProgress.walkDistances(packWorldPoint(x, y, 0), Integer.MAX_VALUE, (from, to) -> {
            int sx = unpackWorldX(from), sy = unpackWorldY(from), nx = unpackWorldX(to), ny = unpackWorldY(to);
            if (nx >= width || ny >= height || !inBounds(flags, nx, ny)) return false;
            var tile = new WorldArea(baseX + sx, baseY + sy, 1, 1, plane);
            return tile.canTravelInDirection(view, nx - sx, ny - sy);
        });
    }

    private static boolean inBounds(int[][] flags, int x, int y) {
        return flags != null && x >= 0 && x < flags.length && flags[x] != null && y >= 0 && y < flags[x].length;
    }

    static int toObject(Map<Integer, Integer> steps, int[][] flags, int x, int y, int maxX, int maxY) {
        int best = Integer.MAX_VALUE;
        for (int i = x - 1; i <= maxX + 1; i++) {
            for (int j = y - 1; j <= maxY + 1; j++) {
                int dx = i < x ? 1 : i > maxX ? -1 : 0;
                int dy = j < y ? 1 : j > maxY ? -1 : 0;
                if (dx != 0 && dy != 0) continue; // Interaction is cardinal or on the footprint.
                Integer cost = steps.get(packWorldPoint(i, j, 0));
                if (cost == null || cost >= best || !inBounds(flags, i + dx, j + dy)) continue;
                if ((flags[i][j] & wall(dx, dy)) == 0 && (flags[i + dx][j + dy] & wall(-dx, -dy)) == 0) best = cost;
            }
        }
        return best;
    }

    // On the final interaction edge a solid object is expected. Only the intervening wall matters.
    private static int wall(int dx, int dy) {
        if (dx != 0) return dx > 0 ? BLOCK_MOVEMENT_EAST : BLOCK_MOVEMENT_WEST;
        return dy > 0 ? BLOCK_MOVEMENT_NORTH : dy < 0 ? BLOCK_MOVEMENT_SOUTH : 0;
    }

    public static int tiles(Map<Integer, Integer> distances, Transport exit, Map<Integer, String> portals) {
        Integer target = exit.objectId();
        if (target == null || distances.isEmpty()) return 0;
        var matches = PohScanner.exitObjects(exit, target, portals);
        int best = Integer.MAX_VALUE;
        for (var entry : distances.entrySet())
            if (matches.test(entry.getKey())) best = Math.min(best, entry.getValue());
        return best == Integer.MAX_VALUE ? 0 : best;
    }
}
