package gps.pathfinder;

import static gps.WorldPointUtil.*;

/**
 * The best tentative cost seen so far for each (tile, bank) search state — the duplicate-enqueue
 * pruner for cost-ordered (settle-dedup) searches. Without it every settled tile re-enqueues each
 * unsettled neighbour, so a map-wide flood appends and queues each tile ~3-4 times; recording the
 * best candidate cost at enqueue time lets non-improving duplicates be skipped BEFORE the node is
 * even created, restoring the enqueue-once economy the old FIFO search had — without its claim-by-
 * first-enqueue incorrectness, because an IMPROVING duplicate still goes through and wins the
 * settle. Same lazily-allocated region layout as {@link VisitedTiles}, with a short per tile.
 * <p>
 * Costs above {@link #MAX_PRUNABLE} are never pruned or recorded (they don't fit the short), so
 * pathological modifier configs lose the optimisation, never correctness.
 */
class TentativeCosts {
    private static final int MAX_PRUNABLE = 30000;
    private final RegionCosts withoutBank;
    private final RegionCosts withBank;

    TentativeCosts(CollisionMap map) {
        withoutBank = new RegionCosts(map);
        withBank = new RegionCosts(map);
    }

    /**
     * Whether an arrival at {@code packedPoint} costing {@code candidate} is known not to improve
     * on an already-queued arrival (prune it); records the candidate as the new best otherwise.
     */
    boolean shouldPrune(int packedPoint, boolean bankVisited, int candidate) {
        if (candidate > MAX_PRUNABLE || candidate < 0) return false;
        RegionCosts costs = bankVisited ? withBank : withoutBank;
        return !costs.improve(unpackWorldX(packedPoint), unpackWorldY(packedPoint), unpackWorldPlane(packedPoint),
            (short) candidate, true);
    }

    void clear() {
        withoutBank.clear();
        withBank.clear();
    }
}
