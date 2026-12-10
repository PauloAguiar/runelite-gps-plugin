package gps;

import gps.pathfinder.*;
import gps.transport.*;
import java.util.*;
import java.util.function.*;
import net.runelite.api.*;

import static gps.WorldPointUtil.unpackWorldX;
import static gps.WorldPointUtil.unpackWorldY;
import static gps.transport.TransportType.*;

/**
 * What GPS knows about the player-owned house (plan step L18, out of the plugin class): the
 * model area route tiles live in, the template regions a live house scene is assembled from,
 * the exit-transport label for a route that ends inside, and the live scene scanned for furniture.
 */
public final class PlayerOwnedHouse {
    /** The virtual tile from which the route graph offers the house's confirmed exits. */
    public static final int LANDING = WorldPointUtil.packWorldPoint(1923, 5709, 0);
    // The POH model area (the transport data's y 5696 band) route tiles use. MIN_X is 1856 to
    // exclude the Daddy's Home miniquest area.
    private static final int MIN_X = 1856;
    private static final int MAX_X = 2047;
    private static final int MIN_Y = 5696;
    private static final int MAX_Y = 5767;
    // The map regions LIVE house instances are assembled from (rx 29-32, ry 110-111), distinct
    // from the model area above. Confirmed three ways (2026-07-17): a real house's chunk-dump
    // log, a cache scan (PohTemplateScanTest in shortest-path-tooling; ~13 copies of every room
    // hotspot, one per house STYLE), and the same region set hardcoded by other POH-aware
    // plugins. Every style and house location resolves to these regions. Checking the wrong band
    // here is why presence detection failed repeatedly.
    private static final Set<Integer> TEMPLATE_REGIONS = Set.of(7534, 7535, 7790, 7791, 8046, 8047, 8302, 8303);

    /** Whether a world coordinate lies in the house model area. */
    public static boolean isInside(int x, int y) { return x >= MIN_X && x <= MAX_X && y >= MIN_Y && y <= MAX_Y; }

    /**
     * Whether the world view is a player-owned house: an instance whose loaded map regions
     * (which for instances are the TEMPLATE regions the scene is assembled from) include a house
     * template region.
     */
    public static boolean isHouseScene(WorldView worldView) {
        if (worldView == null || !worldView.isInstance()) return false;
        int[] regions = worldView.getMapRegions();
        if (regions != null) {
            for (int region : regions) {
                if (TEMPLATE_REGIONS.contains(region)) return true;
            }
        }
        return false;
    }

    /**
     * For a destination inside the house, the transport the path takes out of it (the first
     * inside-to-outside edge after {@code currentIndex}), labelled by what it is: a mounted
     * jewellery piece, the nexus, a fairy ring, a spirit tree, the obelisk. Null when the
     * destination is outside, the path leaves the house before a transport, or none is found.
     */
    public static String exitInfo(int destination, List<PathStep> path, int currentIndex,
        BiFunction<PathStep, PathStep, Set<Transport>> transportsForEdge) {
        if (path == null || currentIndex < 0) return null;
        if (!isInside(unpackWorldX(destination), unpackWorldY(destination))) return null;
        for (int i = currentIndex + 1; i < path.size() - 1; i++) {
            int stepLocation = path.get(i).getPackedPosition();
            int nextLocation = path.get(i + 1).getPackedPosition();
            boolean stepInside = isInside(unpackWorldX(stepLocation), unpackWorldY(stepLocation));
            boolean nextInside = isInside(unpackWorldX(nextLocation), unpackWorldY(nextLocation));
            if (stepInside && !nextInside) {
                for (var transport : transportsForEdge.apply(path.get(i), path.get(i + 1))) {
                    String exitInfo = transport.getDisplayInfo();
                    return exitInfo == null || exitInfo.isEmpty() ? null : exitLabel(transport, exitInfo);
                }
                return null;
            }
            if (!stepInside) {
                return null; // left the house without a transport
            }
        }
        return null;
    }

    private static String exitLabel(Transport transport, String exitInfo) {
        TransportType exitType = transport.getType();
        if (TELEPORTATION_BOX.equals(exitType)) {
            String objInfo = transport.getObjectInfo();
            if (objInfo != null && objInfo.contains("Amulet of Glory")) return "Mounted Glory: " + exitInfo;
            if (objInfo != null && objInfo.contains("Mythical cape")) return "Mythical Cape: " + exitInfo;
            if (objInfo != null && objInfo.contains("Xeric's Talisman")) return "Xeric's Talisman: " + exitInfo;
            if (objInfo != null && objInfo.contains("Digsite")) return "Digsite Pendant: " + exitInfo;
            return "Jewelry Box: " + exitInfo;
        }
        // The transport label already identifies a chamber portal or a specific nexus destination.
        if (TELEPORTATION_PORTAL_POH.equals(exitType)) return exitInfo;
        if (FAIRY_RING.equals(exitType)) return "Fairy Ring " + exitInfo;
        if (SPIRIT_TREE.equals(exitType)) return "Spirit Tree: " + exitInfo;
        if (WILDERNESS_OBELISK.equals(exitType)) return "Obelisk: " + exitInfo;
        return exitInfo;
    }

    /** What the furniture detection reads from a loaded scene. */
    static PohDetectionService.Scene scene(WorldView worldView, BooleanSupplier guestNexus) {
        return new PohDetectionService.Scene() {
            @Override public boolean isHouse() {
                return isHouseScene(worldView);
            }

            @Override public boolean roomsLoaded() { return houseChunksLoaded(worldView); }

            @Override public boolean guestNexus() { return guestNexus.getAsBoolean(); }

            @Override public boolean isInstance() {
                return worldView != null && worldView.isInstance();
            }

            @Override public String describeChunks() {
                return WorldPointUtil.describeInstanceChunks(worldView);
            }

            @Override public Set<Integer> objectIds() {
                return sceneObjectIds(worldView);
            }
        };
    }

    /** A mapped house chunk with no scene tiles is still loading, even if the entrance is already visible. */
    static boolean houseChunksLoaded(WorldView view) {
        if (view == null || view.getScene() == null) return false;
        int[][][] chunks = view.getInstanceTemplateChunks();
        Tile[][][] tiles = view.getScene().getTiles();
        if (chunks == null || tiles == null) return false;
        boolean found = false;
        for (int floor = 0; floor < chunks.length; floor++) {
            if (chunks[floor] == null) continue;
            for (int x = 0; x < chunks[floor].length; x++) {
                int[] column = chunks[floor][x];
                if (column == null) continue;
                for (int y = 0; y < column.length; y++) {
                    int chunk = column[y];
                    if (chunk == -1) continue;
                    int region = (WorldPointUtil.unpackChunkTemplateX(chunk) >> 6) * 256 + (WorldPointUtil.unpackChunkTemplateY(chunk) >> 6);
                    if (!TEMPLATE_REGIONS.contains(region)) continue;
                    found = true;
                    if (floor >= tiles.length || !chunkHasTiles(tiles[floor], x * Constants.CHUNK_SIZE, y * Constants.CHUNK_SIZE)) return false;
                }
            }
        }
        return found;
    }

    private static boolean chunkHasTiles(Tile[][] floor, int startX, int startY) {
        if (floor == null) return false;
        for (int x = startX; x < startX + Constants.CHUNK_SIZE && x < floor.length; x++) {
            Tile[] column = floor[x];
            if (column == null) continue;
            for (int y = startY; y < startY + Constants.CHUNK_SIZE && y < column.length; y++)
                if (column[y] != null) return true;
        }
        return false;
    }

    /** The tile walk includes mounted wall decorations and floor-standing cape hangers. */
    private static Set<Integer> sceneObjectIds(WorldView worldView) {
        Set<Integer> ids = new HashSet<>();
        Scene scene = worldView == null ? null : worldView.getScene();
        Tile[][][] tiles = scene == null ? null : scene.getTiles();
        if (tiles == null) return ids;
        for (var plane : tiles) {
            if (plane == null) continue;
            for (var column : plane) {
                if (column == null) continue;
                for (var tile : column) {
                    if (tile == null) continue;
                    DecorativeObject decoration = tile.getDecorativeObject();
                    if (decoration != null) ids.add(decoration.getId());
                    WallObject wall = tile.getWallObject();
                    if (wall != null) ids.add(wall.getId());
                    GameObject[] objects = tile.getGameObjects();
                    if (objects == null) continue;
                    for (var object : objects) {
                        if (object != null) ids.add(object.getId());
                    }
                }
            }
        }
        return ids;
    }
}
