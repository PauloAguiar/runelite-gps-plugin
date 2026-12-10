package gps.pathfinder;

import java.util.*;

import net.runelite.api.coords.*;

import static gps.WorldPointUtil.distanceToArea2D;

public class WildernessChecker {

    private static final WorldArea WILDERNESS_ABOVE_GROUND = new WorldArea(2944, 3525, 448, 448, 0);
    private static final WorldArea WILDERNESS_UNDERGROUND = new WorldArea(2944, 9918, 518, 458, 0);

    private static final WorldArea[] SAFE_AREAS = {
        // Ferox Enclave
        new WorldArea(3123, 3622, 2, 10, 0),
        new WorldArea(3125, 3617, 16, 23, 0),
        new WorldArea(3138, 3636, 18, 10, 0),
        new WorldArea(3141, 3625, 14, 11, 0),
        new WorldArea(3141, 3619, 7, 6, 0),
        // The safe pockets along the southern border
        new WorldArea(2997, 3525, 34, 9, 0),
        new WorldArea(3005, 3534, 21, 10, 0),
        new WorldArea(3000, 3534, 5, 5, 0),
        new WorldArea(3031, 3525, 2, 2, 0),
    };

    private static final WorldArea WILDERNESS_ABOVE_GROUND_LEVEL_20 = new WorldArea(2944, 3680, 448, 448, 0);
    private static final WorldArea WILDERNESS_ABOVE_GROUND_LEVEL_30 = new WorldArea(2944, 3760, 448, 448, 0);
    private static final WorldArea WILDERNESS_UNDERGROUND_LEVEL_20 = new WorldArea(2944, 10075, 518, 301, 0);
    private static final WorldArea WILDERNESS_UNDERGROUND_LEVEL_30 = new WorldArea(2944, 10155, 518, 221, 0);

    public static boolean isInWilderness(int packedPoint) {
        if (distanceToArea2D(packedPoint, WILDERNESS_ABOVE_GROUND) != 0)
            return distanceToArea2D(packedPoint, WILDERNESS_UNDERGROUND) == 0;
        for (WorldArea safe : SAFE_AREAS) if (distanceToArea2D(packedPoint, safe) == 0) return false;
        return true;
    }

    static int level(int tile) {
        if (!isInWilderness(tile)) return 0;
        if (isInLevel30Wilderness(tile)) return 31;
        return isInLevel20Wilderness(tile) ? 30 : 20;
    }

    public static boolean isInWilderness(Set<Integer> packedPoints) {
        for (int packedPoint : packedPoints) {
            if (isInWilderness(packedPoint)) return true;
        }
        return false;
    }

    public static boolean isInLevel20Wilderness(int packedPoint) {
        return distanceToArea2D(packedPoint, WILDERNESS_ABOVE_GROUND_LEVEL_20) == 0
            || distanceToArea2D(packedPoint, WILDERNESS_UNDERGROUND_LEVEL_20) == 0;
    }

    public static boolean isInLevel30Wilderness(int packedPoint) {
        return distanceToArea2D(packedPoint, WILDERNESS_ABOVE_GROUND_LEVEL_30) == 0
            || distanceToArea2D(packedPoint, WILDERNESS_UNDERGROUND_LEVEL_30) == 0;
    }
}
