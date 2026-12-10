package gps.pathfinder;

import java.util.*;

import net.runelite.api.coords.*;

import static gps.WorldPointUtil.distanceToArea2D;
import static gps.transport.parser.TsvParser.resourceRows;

public class WildernessChecker {

    private enum Zone {
        SURFACE, UNDERGROUND, SAFE, LEVEL_20, LEVEL_30;

        private final List<WorldArea> areas = new ArrayList<>();

        boolean contains(int tile) {
            for (int i = 0; i < areas.size(); i++) if (distanceToArea2D(tile, areas.get(i)) == 0) return true;
            return false;
        }
    }

    static {
        for (var row : resourceRows("/wilderness-areas.tsv")) {
            Zone.valueOf(row[0]).areas.add(new WorldArea(Integer.parseInt(row[1]), Integer.parseInt(row[2]),
                Integer.parseInt(row[3]), Integer.parseInt(row[4]), 0));
        }
    }

    public static boolean isInWilderness(int packedPoint) {
        return Zone.SURFACE.contains(packedPoint) ? !Zone.SAFE.contains(packedPoint) : Zone.UNDERGROUND.contains(packedPoint);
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
        return Zone.LEVEL_20.contains(packedPoint);
    }

    public static boolean isInLevel30Wilderness(int packedPoint) {
        return Zone.LEVEL_30.contains(packedPoint);
    }
}
