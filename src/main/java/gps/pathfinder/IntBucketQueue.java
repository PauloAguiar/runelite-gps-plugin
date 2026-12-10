package gps.pathfinder;

import java.util.*;

/**
 * A monotone priority queue of {@code int} node ids keyed by small non-negative integer costs —
 * Dial's algorithm: one bucket per cost, popped in order by a forward-only cursor.
 * Push and pop are O(1), which is what lets the uninformed (no-heuristic) searches keep their old
 * FIFO-era speed after moving to cost-ordered settling: a binary heap pays log n per operation on
 * exactly the searches that explore the most nodes (map-wide "nearest X" floods).
 * <p>
 * Correct for Dijkstra because pops are monotone: every inserted key is {@code >=} the key being
 * expanded (non-negative edges). Within a cost, settle no-bank paths first, then preserve FIFO
 * order within each bank state.
 */
class IntBucketQueue {
    private static final class Bucket {
        final IntDeque direct = new IntDeque(16);
        IntDeque viaBank;

        void add(int id, boolean bankVisited) {
            if (bankVisited) {
                if (viaBank == null) viaBank = new IntDeque(16);
                viaBank.addLast(id);
            }
            else direct.addLast(id);
        }

        int poll() { return direct.isEmpty() && viaBank != null ? viaBank.pollFirst() : direct.pollFirst(); }
    }

    private final ArrayList<Bucket> buckets = new ArrayList<>();
    // The lowest bucket that can still hold anything; only ever moves forward (monotone inserts).
    private int cursor;
    private int size;

    int size() { return size; }

    boolean isEmpty() { return size == 0; }

    void add(int id, int key, boolean bankVisited) {
        if (key < cursor)
            // Monotonicity safety net: never true with non-negative edges, but a backwards insert
            // must not be silently skipped by the cursor.
            cursor = key;
        while (buckets.size() <= key) buckets.add(null);
        Bucket bucket = buckets.get(key);
        if (bucket == null) {
            bucket = new Bucket();
            buckets.set(key, bucket);
        }
        bucket.add(id, bankVisited);
        size++;
    }

    /**
     * @return the minimum-key element, or {@link NodeGraph#NO_NODE} if empty.
     */
    int poll() {
        if (size == 0) return NodeGraph.NO_NODE;
        while (cursor < buckets.size()) {
            Bucket bucket = buckets.get(cursor);
            int node = bucket == null ? NodeGraph.NO_NODE : bucket.poll();
            if (node != NodeGraph.NO_NODE) {
                size--;
                return node;
            }
            cursor++;
        }
        size = 0;
        return NodeGraph.NO_NODE;
    }

    void clear() {
        buckets.clear();
        cursor = 0;
        size = 0;
    }
}
