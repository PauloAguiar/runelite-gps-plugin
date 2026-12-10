package gps.pathfinder;

import static net.runelite.api.Constants.REGION_SIZE;

import java.util.Arrays;
import static gps.WorldPointUtil.*;

public class VisitedTiles {
    private final SplitFlagMap.RegionExtent regionExtents;

    private final long[][] visitedRegionsWithoutBank;
    private final long[][] visitedRegionsWithBank;
    private final CollisionMap map;
    private CooldownFrontier timed;
    // Abstract nodes are visited separately from tile nodes because they represent
    // global search states, not map positions.
    private final boolean[] abstractVisitedWithoutBank = new boolean[AbstractNodeKind.values().length];
    private final boolean[] abstractVisitedWithBank = new boolean[AbstractNodeKind.values().length];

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
        if (regionIndex < 0 || regionIndex >= visitedRegions.length) {
            return true; // Region is out of bounds; report that it's been visited to avoid exploring it
            // further
        }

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
            bank, graph.cost(id), graph.cooldowns(id), graph);
    }

    public boolean getAbstract(AbstractNodeKind abstractKind, boolean bankVisited) {
        return bankVisited ? abstractVisitedWithBank[abstractKind.ordinal()] : abstractVisitedWithoutBank[abstractKind.ordinal()];
    }

    boolean abstractSettled(AbstractNodeKind kind, int tileNode, NodeGraph graph) {
        boolean bank = graph.bankVisited(tileNode);
        return getAbstract(kind, bank) || (timed != null && timed.dominated(0, kind, bank, graph.cost(tileNode),
            graph.cooldowns(tileNode), graph));
    }

    public boolean set(int id, NodeGraph graph) {
        if (graph.cooldowns(id) != 0) {
            if (timed == null) timed = new CooldownFrontier();
            timed.record(id, graph);
            return true;
        }
        if (graph.isTile(id)) return set(graph.packedPosition(id), graph.bankVisited(id));

        AbstractNodeKind abstractKind = graph.abstractKind(id);
        boolean visited = getAbstract(abstractKind, graph.bankVisited(id));
        if (graph.bankVisited(id)) {
            abstractVisitedWithBank[abstractKind.ordinal()] = true;
            // A banked abstract state dominates the equivalent unbanked state.
        }
        abstractVisitedWithoutBank[abstractKind.ordinal()] = true;
        return !visited;
    }

    public boolean set(int x, int y, int plane, boolean bankVisited) {
        int regionIndex = regionExtents.forTile(x, y);
        if (regionIndex < 0 || regionIndex >= visitedRegionsWithoutBank.length) {
            return false; // Region is out of bounds; report that it's been visited to avoid exploring it
            // further
        }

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
        Arrays.fill(abstractVisitedWithoutBank, false);
        Arrays.fill(abstractVisitedWithBank, false);
    }
}
