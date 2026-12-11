package gps;

import gps.pathfinder.OrdinalDirection;
import java.io.*;
import java.util.*;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;

import static gps.transport.parser.TsvParser.forEachResourceRow;
import static gps.WorldPointUtil.dxdy;
import static gps.WorldPointUtil.packWorldPoint;
import static gps.WorldPointUtil.unpackWorldPlane;
import static gps.WorldPointUtil.unpackWorldX;
import static gps.WorldPointUtil.unpackWorldY;

/**
 * Openable doors and gates the collision map bakes passable, indexed by tile.
 *
 * The collision extraction treats every wall object with wallOrDoor set as open, so the
 * pathfinder happily routes through doors that are currently closed in the game — with no cue
 * that the walk will stop at them. This registry (dumped from the cache by the tooling repo's
 * doorDump task into doors.tsv) lets the path overlay find the door sitting on a walk edge so
 * it can hint "Open Door" while the closed object still stands in the scene.
 *
 * For straight walls (location type 0) the orientation identifies the tile edge the door
 * occupies: 0 = west, 1 = north, 2 = east, 3 = south. A walk between two adjacent tiles is
 * gated by a door on the crossed edge of either tile. Diagonal-wall doors (type 9) block the
 * whole tile, so any edge touching their tile matches.
 */
@Slf4j public class ClosedDoors {
    private static final String RESOURCE_PATH = "/doors.tsv";

    private static final int ORIENTATION_WEST = 0;
    private static final int ORIENTATION_NORTH = 1;
    private static final int ORIENTATION_EAST = 2;
    private static final int ORIENTATION_SOUTH = 3;

    private static final int TYPE_WALL_STRAIGHT = 0;

    /**
     * Game ticks a route is charged per door it walks through: ~1 tick for the door to swing open
     * plus the stop-and-click reaction overhead. Deliberately priced so that walking a handful of
     * tiles around a doorway beats going through it. The search charges this on the crossing edge
     * (see CollisionMap) and the directions bill the same on the "Open X" step, so the route card
     * ETA and the overlay agree.
     */
    public static final int COST_TICKS = 3;

    @RequiredArgsConstructor(access = AccessLevel.PACKAGE) public static final class Door {
        public final int id;
        public final String name;
        public final int packedPosition;
        public final int type;
        public final int orientation;
        // True when the map data places this door in its OPEN state (its id has "Close").
        // Then presence of the id means passable, absence means someone closed it — the
        // inverse of the usual closed-variant test — and the recorded orientation is the
        // swung-open position, not the doorway edge.
        public final boolean placedOpen;

    }

    /**
     * Live scene state of a door, from whichever variant the map places there.
     */
    public enum State {
        OPEN,
        CLOSED,
        UNKNOWN
    }

    public static State state(Client client, Door door) {
        SceneObjects.Presence presence = SceneObjects.presence(client, door.packedPosition, door.id);
        if (presence == SceneObjects.Presence.OUT_OF_SCENE) return State.UNKNOWN;
        boolean present = presence == SceneObjects.Presence.PRESENT;
        return door.placedOpen == present ? State.OPEN : State.CLOSED;
    }

    private static final class Registry {
        static final Map<Integer, List<Door>> DOORS = loadFromResource();
        static final PrimitiveIntHashMap<Integer> MASKS = buildEdgeMasks();
    }

    /**
     * Packed tile -> bitmask of walk directions (bit i = {@code OrdinalDirection} ordinal i) that
     * cross a door when leaving that tile. Both sides of every doorway carry a bit, so the search
     * only ever looks up the tile it is expanding. Diagonal bits follow {@link #doorBetween}'s
     * semantics: a diagonal step is gated when any of its component cardinal boundaries is.
     * Doors placed open in the map data are skipped here exactly as in {@link #doorAt}.
     */
    public static Map<Integer, Integer> edgeMasks() {
        var copy = new HashMap<Integer, Integer>();
        Registry.MASKS.forEach(copy::put);
        return copy;
    }

    /**
     * The same masks keyed by primitive int: the search looks one up per expanded tile, and the
     * boxed map allocated an Integer per lookup (plan step N2). Mask values are small, so the
     * stored Integers are the cached ones and a hit allocates nothing.
     */
    public static PrimitiveIntHashMap<Integer> edgeMaskIndex() { return Registry.MASKS; }

    private static PrimitiveIntHashMap<Integer> buildEdgeMasks() {
        // Both ends of every crossing, including diagonal corner crossings, are at most one
        // tile from the door. Reuse the directions lookup so search and guidance always agree.
        var candidates = new HashSet<Integer>();
        for (int door : Registry.DOORS.keySet()) {
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) candidates.add(dxdy(door, x, y));
            }
        }
        var directions = OrdinalDirection.values();
        var masks = new PrimitiveIntHashMap<Integer>(candidates.size());
        for (int tile : candidates) {
            int mask = 0;
            for (var direction : directions) {
                if (doorBetween(tile, direction.stepFrom(tile)) != null) mask |= 1 << direction.ordinal();
            }
            if (mask != 0) masks.put(tile, mask);
        }
        return masks;
    }

    /**
     * The door gating the walk between two adjacent tiles on the same plane, or null when the
     * boundary is doorless (or the tiles aren't an adjacent same-plane pair). Diagonal steps
     * are gated by any of their four component boundaries.
     */
    public static Door doorBetween(int from, int to) {
        int plane = unpackWorldPlane(from);
        if (plane != unpackWorldPlane(to)) return null;
        int fromX = unpackWorldX(from);
        int fromY = unpackWorldY(from);
        int dx = unpackWorldX(to) - fromX;
        int dy = unpackWorldY(to) - fromY;
        if ((dx == 0 && dy == 0) || Math.abs(dx) > 1 || Math.abs(dy) > 1) return null;

        if (dx != 0 && dy != 0) {
            // A diagonal step crosses a corner: it is blocked if any of the boundaries of the
            // two cardinal detours around that corner has a closed door.
            int cornerX = packWorldPoint(fromX + dx, fromY, plane);
            int cornerY = packWorldPoint(fromX, fromY + dy, plane);
            Door door = doorBetween(from, cornerX);
            if (door == null) door = doorBetween(from, cornerY);
            if (door == null) door = doorBetween(cornerX, to);
            if (door == null) door = doorBetween(cornerY, to);
            return door;
        }

        int facing = dx > 0 ? ORIENTATION_EAST : dx < 0 ? ORIENTATION_WEST : dy > 0 ? ORIENTATION_NORTH : ORIENTATION_SOUTH;
        Door door = doorAt(from, facing);
        if (door == null) door = doorAt(to, opposite(facing));
        return door;
    }

    private static Door doorAt(int packedPosition, int facing) {
        List<Door> doors = Registry.DOORS.get(packedPosition);
        if (doors == null) return null;
        for (var door : doors) {
            // Doors placed OPEN in the map data are open by default. Their rare closed state can't
            // be read reliably from the scene — the swung-open leaf anchors to a neighbouring tile,
            // so a presence check at the doorway misses it and wrongly reports "closed", which
            // false-blocked open doorways. They're skipped: an open door needs no hint, and never
            // blocking one is far better than blocking one that's actually open.
            if (door.placedOpen) continue;
            // Straight walls sit on one edge; anything else (diagonal walls, corner pieces) blocks
            // its whole tile, so every edge of the tile matches.
            if (door.type != TYPE_WALL_STRAIGHT || door.orientation == facing) return door;
        }
        return null;
    }

    private static int opposite(int orientation) { return (orientation + 2) % 4; }

    private static Map<Integer, List<Door>> loadFromResource() {
        Map<Integer, List<Door>> result = new HashMap<>();
        try {
            forEachResourceRow(RESOURCE_PATH, fields -> {
                if (fields.length < 7) {
                    log.warn("Skipping malformed door row: {}", Arrays.toString(fields));
                    return;
                }
                try {
                    int id = Integer.parseInt(fields[0]);
                    int tile = packWorldPoint(Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), Integer.parseInt(fields[4]));
                    int type = Integer.parseInt(fields[5]);
                    int orientation = Integer.parseInt(fields[6]);
                    boolean open = fields.length > 9 && "open".equals(fields[9]);
                    result.computeIfAbsent(tile, k -> new ArrayList<>(1)).add(new Door(id, fields[1], tile, type, orientation, open));
                }
                catch (NumberFormatException e) {
                    log.warn("Skipping non-numeric door row: {}", Arrays.toString(fields));
                }
            });
        }
        catch (IOException e) {
            log.error("Failed to load door registry from {}", RESOURCE_PATH, e);
        }
        return result;
    }
}
