package gps.pathfinder;

import static net.runelite.api.Constants.REGION_SIZE;

import java.util.Arrays;
import java.util.EnumSet;
import static gps.WorldPointUtil.*;

public class VisitedTiles {
    private final SplitFlagMap.RegionExtent regionExtents;

    private final long[][] visitedRegionsWithoutBank;
    private final long[][] visitedRegionsWithBank;
    private final CollisionMap map;
    private CooldownFrontier timed;
    // Abstract nodes are visited separately from tile nodes because they represent
    // global search states, not map positions.
    private final EnumSet<AbstractNodeKind> abstractWithoutBank = EnumSet.noneOf(AbstractNodeKind.class);
    private final EnumSet<AbstractNodeKind> abstractWithBank = EnumSet.noneOf(AbstractNodeKind.class);

    public VisitedTiles(CollisionMap map) {
        this.map = map;
        regionExtents = SplitFlagMap.getRegionExtents();
        visitedRegionsWithoutBank = new long[regionExtents.regionCount()][];
        visitedRegionsWithBank = new long[regionExtents.regionCount()][];
    }

    public boolean get(int packedPoint, boolean bankVisited) {
        return get(unpackWorldX(packedPoint), unpackWorldY(packedPoint), unpackWorldPlane(packedPoint), bankVisited);
    }

    public boolean get(int x, int y, int plane, boolean bankVisited) {
        long[][] visitedRegions = bankVisited ? visitedRegionsWithBank : visitedRegionsWithoutBank;
        int regionIndex = regionExtents.forTile(x, y);
        if (regionIndex < 0) return true;

        long[] region = visitedRegions[regionIndex];
        // An unknown region is unexplored. A missing plane in a known region is out of bounds.
        return region != null && (plane >= region.length / REGION_SIZE || (region[row(y, plane)] & (1L << (x % REGION_SIZE))) != 0);
    }

    public boolean set(int packedPoint, boolean bankVisited) {
        return set(unpackWorldX(packedPoint), unpackWorldY(packedPoint), unpackWorldPlane(packedPoint), bankVisited);
    }

    public boolean get(int id, NodeGraph graph) {
        boolean bank = graph.bankVisited(id);
        if (graph.isTile(id)) {
            if (get(graph.packedPosition(id), bank)) return true;
        }
        else if (getAbstract(graph.abstractKind(id), bank)) return true;
        return timed != null && timed.dominated(graph.packedPosition(id), graph.isTile(id) ? null : graph.abstractKind(id),
            bank, id, graph);
    }

    public boolean getAbstract(AbstractNodeKind abstractKind, boolean bankVisited) {
        return (bankVisited ? abstractWithBank : abstractWithoutBank).contains(abstractKind);
    }

    boolean abstractSettled(AbstractNodeKind kind, int tileNode, NodeGraph graph) {
        boolean bank = graph.bankVisited(tileNode);
        return getAbstract(kind, bank) || (timed != null && timed.dominated(0, kind, bank, tileNode, graph));
    }

    public boolean set(int id, NodeGraph graph) {
        if (graph.cooldowns(id) != 0 || graph.journey != null && graph.supplies(id) != 0) {
            if (timed == null) timed = new CooldownFrontier();
            timed.record(id, graph);
            return true;
        }
        if (graph.isTile(id)) return set(graph.packedPosition(id), graph.bankVisited(id));

        var kind = graph.abstractKind(id);
        boolean unique = abstractWithoutBank.add(kind);
        return graph.bankVisited(id) ? abstractWithBank.add(kind) : unique;
    }

    public boolean set(int x, int y, int plane, boolean bankVisited) {
        int regionIndex = regionExtents.forTile(x, y);
        if (regionIndex < 0) return false;

        // A banked tile also dominates its unbanked counterpart.
        boolean unique = setInRegion(visitedRegionsWithoutBank, regionIndex, x, y, plane);
        return bankVisited ? setInRegion(visitedRegionsWithBank, regionIndex, x, y, plane) : unique;
    }

    // One 64-bit word per row of tiles on a plane.
    private static int row(int y, int plane) { return plane * REGION_SIZE + y % REGION_SIZE; }

    private boolean setInRegion(long[][] visitedRegions, int regionIndex, int x, int y, int plane) {
        long[] region = visitedRegions[regionIndex];
        if (region == null) {
            region = new long[map.getRegionPlaneCounts(regionIndex) * REGION_SIZE];
            visitedRegions[regionIndex] = region;
        }
        if (plane >= region.length / REGION_SIZE) return false;
        int row = row(y, plane);
        long bit = 1L << (x % REGION_SIZE);
        boolean unique = (region[row] & bit) == 0;
        region[row] |= bit;
        return unique;
    }

    public void clear() {
        timed = null;
        Arrays.fill(visitedRegionsWithoutBank, null);
        Arrays.fill(visitedRegionsWithBank, null);
        abstractWithoutBank.clear();
        abstractWithBank.clear();
    }
}
