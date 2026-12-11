package gps;

import java.util.*;
import net.runelite.api.*;
import static net.runelite.api.Constants.CHUNK_SIZE;
import static net.runelite.api.Perspective.LOCAL_COORD_BITS;
import net.runelite.api.coords.*;

/**
 * Utility functions for packing, unpacking, and transforming {@link WorldPoint}
 * coordinates as compact {@code int} values.
 * <p>
 * A packed world point encodes {@code x}, {@code y}, and {@code plane} into a
 * single 32-bit integer using:
 *
 * <pre>
 * bits 0..14   : x (15 bits)
 * bits 15..29  : y (15 bits)
 * bits 30..31  : plane (2 bits)
 * </pre>
 * <p>
 * This representation allows efficient storage and hashing of coordinates
 * within the pathfinding data structures.
 */
public class WorldPointUtil {
    public static final int CHEBYSHEV_DISTANCE_METRIC = 1;
    public static final int EUCLIDEAN_SQUARED_DISTANCE_METRIC = 1414213562;
    public static final int MANHATTAN_DISTANCE_METRIC = 2;
    public static final int UNDEFINED = -1;

    /**
     * Packs a {@link WorldPoint} into a compact {@code int} encoding.
     *
     * @param point world point (may be {@code null}).
     * @return packed integer value, or {@link #UNDEFINED} if {@code point} is
     * {@code null}.
     */
    public static int packWorldPoint(WorldPoint point) {
        if (point == null) return -1;
        return packWorldPoint(point.getX(), point.getY(), point.getPlane());
    }

    /**
     * Packs the provided coordinate triple into a single {@code int}.
     * First 15 bits are {@code x}, next 15 bits are {@code y}, final 2 bits are the
     * plane.
     * Values are masked into range; overflow bits are discarded.
     *
     * @param x     world x (0..32767 effectively supported).
     * @param y     world y (0..32767 effectively supported).
     * @param plane plane (0..3).
     * @return packed integer representation.
     */
    public static int packWorldPoint(int x, int y, int plane) {
        return (x & 0x7FFF) | ((y & 0x7FFF) << 15) | ((plane & 0x3) << 30);
    }

    /**
     * Unpacks a packed world point into a new {@link WorldPoint} instance.
     *
     * @param packedPoint packed coordinate.
     * @return decoded {@link WorldPoint}.
     */
    public static WorldPoint unpackWorldPoint(int packedPoint) {
        int x = unpackWorldX(packedPoint);
        int y = unpackWorldY(packedPoint);
        int plane = unpackWorldPlane(packedPoint);
        return new WorldPoint(x, y, plane);
    }

    /**
     * Extracts the x component from a packed world point.
     *
     * @param packedPoint packed coordinate.
     * @return x value.
     */
    public static int unpackWorldX(int packedPoint) { return packedPoint & 0x7FFF; }

    /**
     * Extracts the y component from a packed world point.
     *
     * @param packedPoint packed coordinate.
     * @return y value.
     */
    public static int unpackWorldY(int packedPoint) { return (packedPoint >> 15) & 0x7FFF; }

    /**
     * Extracts the plane component from a packed world point.
     *
     * @param packedPoint packed coordinate.
     * @return plane value (0..3).
     */
    public static int unpackWorldPlane(int packedPoint) { return (packedPoint >> 30) & 0x3; }

    /**
     * Offsets a packed world point by {@code (dx, dy)} on the same plane.
     *
     * @param packedPoint base packed point.
     * @param dx          delta x to add.
     * @param dy          delta y to add.
     * @return packed point after applying deltas.
     */
    public static int dxdy(int packedPoint, int dx, int dy) {
        int x = unpackWorldX(packedPoint);
        int y = unpackWorldY(packedPoint);
        int z = unpackWorldPlane(packedPoint);
        return packWorldPoint(x + dx, y + dy, z);
    }

    /**
     * Computes the distance between two packed points using Chebyshev metric
     * (diagonal = 1).
     */
    public static int distanceBetween(int previousPacked, int currentPacked) {
        return distanceBetween(previousPacked, currentPacked, 1);
    }

    /** Distance to the closest tile on this plane. An empty set has no reachable target. */
    static int nearestDistance(int origin, Set<Integer> targets) {
        int best = Integer.MAX_VALUE;
        for (int target : targets) best = Math.min(best, distanceBetween(origin, target));
        return best;
    }

    /**
     * Computes the 2D distance (ignoring plane) between two packed points using
     * Chebyshev metric (diagonal = 1).
     */
    public static int distanceBetween2D(int previousPacked, int currentPacked) {
        return distanceBetween2D(previousPacked, currentPacked, 1);
    }

    /**
     * Computes distance between two packed points with selectable distance metric.
     *
     * @param previousPacked first packed point.
     * @param currentPacked  second packed point.
     * @param diagonal       {@code 1} for Chebyshev (max), {@code 2} for Manhattan
     *                       (sum). Otherwise returns Euclidean squared distance.
     * @return distance or {@code Integer.MAX_VALUE} if plane differs.
     */
    public static int distanceBetween(int previousPacked, int currentPacked, int diagonal) {
        return unpackWorldPlane(previousPacked) == unpackWorldPlane(currentPacked)
            ? distanceBetween2D(previousPacked, currentPacked, diagonal) : Integer.MAX_VALUE;
    }

    /**
     * Computes 2D distance (ignoring plane) between two packed points with
     * selectable metric.
     *
     * @see #distanceBetween(int, int, int, int, int, int, int)
     */
    public static int distanceBetween2D(int previousPacked, int currentPacked, int diagonal) {
        return distanceBetween2D(unpackWorldX(previousPacked), unpackWorldY(previousPacked),
            unpackWorldX(currentPacked), unpackWorldY(currentPacked), diagonal);
    }

    /**
     * Computes distance between two coordinates with selectable metric; returns
     * {@code Integer.MAX_VALUE} if planes differ.
     *
     * @param previousX x of first point.
     * @param previousY y of first point.
     * @param previousZ plane of first point.
     * @param currentX  x of second point.
     * @param currentY  y of second point.
     * @param currentZ  plane of second point.
     * @param diagonal  metric selector ({@code 1}=Chebyshev, {@code 2}=Manhattan,
     *                  otherwise Euclidean squared distance).
     * @return distance or {@code Integer.MAX_VALUE} if planes differ.
     */
    public static int distanceBetween(int previousX, int previousY, int previousZ, int currentX, int currentY, int currentZ, int diagonal) {
        return previousZ == currentZ ? distanceBetween2D(previousX, previousY, currentX, currentY, diagonal) : Integer.MAX_VALUE;
    }

    /**
     * Computes a 2D distance using either Chebyshev, Manhattan or Euclidean squared
     * distance metric.
     *
     * @param previousX x of first point.
     * @param previousY y of first point.
     * @param currentX  x of second point.
     * @param currentY  y of second point.
     * @param diagonal  metric selector ({@code 1}=Chebyshev, {@code 2}=Manhattan,
     *                  otherwise Euclidean squared distance).
     * @return distance.
     */
    public static int distanceBetween2D(int previousX, int previousY, int currentX, int currentY, int diagonal) {
        int dx = previousX - currentX;
        int dy = previousY - currentY;

        if (diagonal == CHEBYSHEV_DISTANCE_METRIC) return Math.max(Math.abs(dx), Math.abs(dy));
        else if (diagonal == MANHATTAN_DISTANCE_METRIC) return Math.abs(dx) + Math.abs(dy);

        return dx * dx + dy * dy;
    }

    /**
     * Convenience overload using Chebyshev distance between two
     * {@link WorldPoint}s.
     */
    public static int distanceBetween(WorldPoint previous, WorldPoint current) {
        return distanceBetween(previous, current, 1);
    }

    /**
     * Distance between two {@link WorldPoint}s with selectable metric.
     *
     * @see #distanceBetween(int, int, int, int, int, int, int)
     */
    public static int distanceBetween(WorldPoint previous, WorldPoint current, int diagonal) {
        return distanceBetween(previous.getX(), previous.getY(), previous.getPlane(),
            current.getX(), current.getY(), current.getPlane(), diagonal);
    }

    /** A named surface rectangle stored as name, x, y, width, height in a game data table. */
    public static WorldArea surfaceArea(String[] row) {
        return new WorldArea(Integer.parseInt(row[1]), Integer.parseInt(row[2]), Integer.parseInt(row[3]), Integer.parseInt(row[4]), 0);
    }

    /**
     * Distance from a packed point to a {@link WorldArea} using Chebyshev metric,
     * respecting plane.
     * Returns {@code Integer.MAX_VALUE} if the plane differs.
     */
    public static int distanceToArea(int packedPoint, WorldArea area) {
        int plane = unpackWorldPlane(packedPoint);
        if (area.getPlane() != plane) return Integer.MAX_VALUE;
        return distanceToArea2D(packedPoint, area);
    }

    /**
     * 2D distance (Chebyshev) from a packed point to a {@link WorldArea} ignoring
     * plane, equivalent to
     * {@link WorldArea#distanceTo(WorldPoint)} semantics in 2D.
     */
    public static int distanceToArea2D(int packedPoint, WorldArea area) {
        int y = unpackWorldY(packedPoint);
        int x = unpackWorldX(packedPoint);
        int areaMaxX = area.getX() + area.getWidth() - 1;
        int areaMaxY = area.getY() + area.getHeight() - 1;
        int dx = Math.max(Math.max(area.getX() - x, 0), x - areaMaxX);
        int dy = Math.max(Math.max(area.getY() - y, 0), y - areaMaxY);

        return Math.max(dx, dy);
    }

    static int unpackChunkTemplateY(int chunkData) { return (chunkData >> 3 & 0x7FF) * CHUNK_SIZE; }

    static int unpackChunkTemplateX(int chunkData) { return (chunkData >> 14 & 0x3FF) * CHUNK_SIZE; }

    private static int unpackChunkTemplatePlane(int chunkData) { return chunkData >> 24 & 0x3; }

    /**
     * A one-line summary of an instance's template chunk origins, for debug logging: how many
     * distinct ones, their x and y spans and planes, so a house's 7040 band shows at a glance.
     * "not an instance" when the world view isn't one.
     */
    public static String describeInstanceChunks(WorldView worldView) {
        if (worldView == null || !worldView.isInstance()) return "not an instance";
        int[][][] chunks = worldView.getInstanceTemplateChunks();
        if (chunks == null) return "no chunk data";
        Set<Integer> seen = new HashSet<>();
        var planes = new TreeSet<Integer>();
        var xs = new IntSummaryStatistics();
        var ys = new IntSummaryStatistics();
        for (var planeChunks : chunks) {
            if (planeChunks == null) continue;
            for (var column : planeChunks) {
                if (column == null) continue;
                for (int chunkData : column) {
                    if (chunkData == -1 || !seen.add(chunkData)) continue;
                    xs.accept(unpackChunkTemplateX(chunkData));
                    ys.accept(unpackChunkTemplateY(chunkData));
                    planes.add(unpackChunkTemplatePlane(chunkData));
                }
            }
        }
        if (seen.isEmpty()) return "all chunks empty";
        var text = new StringBuilder(seen.size() + " template chunks, x " + xs.getMin() + ".." + xs.getMax() + ", y " + ys.getMin() + ".." + ys.getMax() + ", planes");
        for (int plane : planes) text.append(' ').append(plane);
        return text.toString();
    }

    public static int fromLocalInstance(Client client, Player localPlayer) {
        int worldViewId = localPlayer.getWorldView().getId();
        if (worldViewId != WorldView.TOPLEVEL) {
            // The boat is a WorldEntity in the top level; byIndex is briefly null during view
            // transitions (boarding, chunk swaps) — a single NPE here used to stall every
            // position consumer for the rest of the session. Resolution goes through
            // RuneLite's own fromLocalInstance, which stays correct on the open sea
            // (port-tasks' path matching depends on the same call mid-sail).
            WorldEntity worldEntity = client.getTopLevelWorldView().worldEntities().byIndex(worldViewId);
            LocalPoint boatLocal = worldEntity == null ? null : worldEntity.getLocalLocation();
            return boatLocal == null ? UNDEFINED : fromLocalInstance(client, boatLocal);
        }
        return fromLocalInstance(client, localPlayer.getLocalLocation());
    }

    /**
     * Converts an instanced {@link LocalPoint} to its corresponding packed world
     * point coordinate, resolving the
     * underlying template chunk mapping and rotation.
     *
     * @param client     RuneLite client.
     * @param localPoint local scene coordinate.
     * @return packed world point.
     */
    public static int fromLocalInstance(Client client, LocalPoint localPoint) {
        WorldView worldView = client.getWorldView(localPoint.getWorldView());
        int plane = worldView.getPlane();

        if (!worldView.isInstance()) {
            return packWorldPoint((localPoint.getX() >> LOCAL_COORD_BITS) + worldView.getBaseX(),
                (localPoint.getY() >> LOCAL_COORD_BITS) + worldView.getBaseY(),
                plane);
        }

        return packWorldPoint(WorldPoint.fromLocalInstance(client, localPoint, plane));
    }

    /**
     * Converts a packed world point to one or more packed world points representing
     * its locations within an instanced
     * map (e.g., dungeons or raids). If the current top-level world is not
     * instanced, the result contains exactly the
     * original point.
     *
     * @param client      RuneLite client.
     * @param packedPoint packed world coordinate.
     * @return list of packed coordinates valid in the current instance.
     */
    public static PrimitiveIntList toLocalInstance(Client client, int packedPoint) {
        WorldView worldView = client.getTopLevelWorldView();

        var worldPoints = new PrimitiveIntList();
        if (!worldView.isInstance()) {
            worldPoints.add(packedPoint);
            return worldPoints;
        }

        for (WorldPoint tile : WorldPoint.toLocalInstance(worldView, unpackWorldPoint(packedPoint)))
            worldPoints.add(packWorldPoint(tile));
        return worldPoints;
    }

    /**
     * Converts a packed world point into a {@link LocalPoint} relative to the
     * top-level world view if it resides in
     * the currently loaded scene and on the same plane; returns {@code null}
     * otherwise.
     *
     * @param client      RuneLite client.
     * @param packedPoint packed world point.
     * @return {@link LocalPoint} or {@code null} if out of scene or plane.
     */
    public static LocalPoint toLocalPoint(Client client, int packedPoint) {
        WorldView worldView = client.getTopLevelWorldView();

        if (worldView.getPlane() != unpackWorldPlane(packedPoint)) return null;

        return LocalPoint.fromWorld(worldView, unpackWorldX(packedPoint), unpackWorldY(packedPoint));
    }
}
