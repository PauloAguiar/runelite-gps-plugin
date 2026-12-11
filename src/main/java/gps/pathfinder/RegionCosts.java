package gps.pathfinder;

import java.util.Arrays;
import static gps.WorldPointUtil.*;
import static net.runelite.api.Constants.REGION_SIZE;

/** Sparse cost grid shared by the forward search and the reverse distance field. */
final class RegionCosts {
    private static final short EMPTY = -1;
    private final CollisionMap map;
    private final SplitFlagMap.RegionExtent bounds = SplitFlagMap.getRegionExtents();
    private final short[][] regions = new short[bounds.regionCount()][];

    RegionCosts(CollisionMap map) { this.map = map; }

    int distance(int packed) {
        int x = unpackWorldX(packed), y = unpackWorldY(packed);
        int index = bounds.forTile(x, y);
        if (index < 0 || regions[index] == null) return DistanceField.UNREACHED;
        short[] region = regions[index];
        int tile = tileIndex(x, y, unpackWorldPlane(packed));
        return tile < 0 || tile >= region.length || region[tile] == EMPTY ? DistanceField.UNREACHED : region[tile];
    }

    /** An unmapped tile cannot enter the reverse field, but its cost alone must never prune a forward search. */
    boolean improve(int packed, short candidate, boolean keepUnmapped) {
        int x = unpackWorldX(packed), y = unpackWorldY(packed);
        int index = bounds.forTile(x, y);
        if (index < 0) return keepUnmapped;
        short[] region = regions[index];
        if (region == null) {
            region = new short[map.getRegionPlaneCounts(index) * REGION_SIZE * REGION_SIZE];
            Arrays.fill(region, EMPTY);
            regions[index] = region;
        }
        int tile = tileIndex(x, y, unpackWorldPlane(packed));
        if (tile < 0 || tile >= region.length) return keepUnmapped;
        if (region[tile] != EMPTY && region[tile] <= candidate) return false;
        region[tile] = candidate;
        return true;
    }

    private static int tileIndex(int x, int y, int plane) {
        return (plane * REGION_SIZE + y % REGION_SIZE) * REGION_SIZE + x % REGION_SIZE;
    }

    void clear() { Arrays.fill(regions, null); }
}
