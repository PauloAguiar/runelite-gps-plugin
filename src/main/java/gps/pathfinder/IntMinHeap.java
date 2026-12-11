package gps.pathfinder;

/**
 * A binary min-heap of primitive {@code int} node ids ordered by {@link NodeGraph#orderCost} (the
 * accumulated cost, plus the heuristic in A* mode).
 * <p>
 * Replaces the {@code PriorityQueue<TransportNode>} pending queue in {@link Pathfinder} so transport
 * candidates are stored as int ids rather than boxed node objects. The ordering key is fixed when a
 * node is created, so no decrease-key support is needed; the pathfinder discards stale costlier
 * duplicates with its dequeue-time visited re-check. Single-threaded (worker only), matching the
 * queue it replaces.
 */
final class IntMinHeap extends LongHeap {
    private final NodeGraph graph;

    IntMinHeap(NodeGraph graph, int initialCapacity) {
        super(initialCapacity);
        this.graph = graph;
    }

    /**
     * Order by f, then prefer no bank visit, higher g, and finally creation order.
     * <p>
     * The g tie-break is what keeps a near-exact heuristic from flooding its own plateau: every
     * tile on any optimal corridor shares the same f, so f-only ordering explores that whole
     * plateau breadth-first — for a long walk that is the entire diamond of equal-cost grid paths
     * (hundreds of thousands of tiles) — before the target can pop. Preferring the higher g among
     * equal f always advances the deepest node (the one closest to the goal), so the search dives
     * down one corridor and reaches the target having settled little beside it. Any tie-break
     * among equal f is optimality-neutral under a consistent heuristic.
     * <p>
     * The final id (creation order) tie-break keeps the claims of same-f same-g tiles mirroring
     * the FIFO search's (cardinals are generated first), which produces the long straight runs
     * that match the game's own click-walk movement, and makes searches fully deterministic.
     */
    @Override protected boolean less(long left, long right) {
        int a = (int) left, b = (int) right;
        int costA = graph.orderCost(a);
        int costB = graph.orderCost(b);
        if (costA != costB) return costA < costB;
        boolean bankA = graph.bankVisited(a);
        if (bankA != graph.bankVisited(b)) return !bankA;
        int gA = graph.cost(a);
        int gB = graph.cost(b);
        if (gA != gB) return gA > gB;
        return a < b;
    }

}
