package gps.pathfinder;

import gps.PrimitiveIntHashMap;
import gps.WorldPointUtil;

/** Additional settled labels only for journeys with a running timer. Ordinary tiles keep the bitmap fast path. */
final class CooldownFrontier {
    private final PrimitiveIntHashMap<int[]> regions = new PrimitiveIntHashMap<>(16);
    private final PrimitiveIntHashMap<Integer> older = new PrimitiveIntHashMap<>(16);
    private final int[][] abstracts = new int[2][AbstractNodeKind.values().length];

    boolean dominated(int tile, AbstractNodeKind kind, boolean bank, int node, NodeGraph graph) {
        return dominated(head(tile, kind, bank), node, graph) || (!bank && dominated(head(tile, kind, true), node, graph));
    }

    private boolean dominated(int head, int node, NodeGraph graph) {
        int cost = graph.cost(node), timers = graph.cooldowns(node);
        while (head != 0) {
            int id = head - 1;
            int margin = cost - graph.cost(id);
            int prior = graph.cooldowns(id);
            // The earlier arrival can spend its cost advantage waiting. Only whole ticks can be waited.
            if ((graph.journey == null || graph.supplies(id) == 0 || graph.supplies(id) == graph.supplies(node))
                && margin >= 0 && TravelCooldowns.home(prior) - TravelCooldowns.home(timers) <= (margin & ~1)
                && TravelCooldowns.minigame(prior) - TravelCooldowns.minigame(timers) <= (margin & ~1)) return true;
            head = older.getOrDefault(id, 0);
        }
        return false;
    }

    private static int region(int tile, boolean bank) {
        return (WorldPointUtil.unpackWorldX(tile) >>> 6) | (WorldPointUtil.unpackWorldY(tile) >>> 6) << 9
            | WorldPointUtil.unpackWorldPlane(tile) << 18 | (bank ? 1 << 20 : 0);
    }

    private static int slot(int tile) {
        return (WorldPointUtil.unpackWorldX(tile) & 63) | (WorldPointUtil.unpackWorldY(tile) & 63) << 6;
    }

    private int head(int tile, AbstractNodeKind kind, boolean bank) {
        if (kind != null) return abstracts[bank ? 1 : 0][kind.ordinal()];
        int[] cells = regions.get(region(tile, bank));
        return cells == null ? 0 : cells[slot(tile)];
    }

    void record(int id, NodeGraph graph) {
        int tile = graph.packedPosition(id);
        AbstractNodeKind kind = graph.isTile(id) ? null : graph.abstractKind(id);
        boolean bank = graph.bankVisited(id);
        int prior = head(tile, kind, bank);
        if (prior != 0) older.put(id, prior);
        if (kind != null) abstracts[bank ? 1 : 0][kind.ordinal()] = id + 1;
        else {
            int key = region(tile, bank);
            int[] cells = regions.get(key);
            if (cells == null) {
                cells = new int[64 * 64];
                regions.put(key, cells);
            }
            cells[slot(tile)] = id + 1;
        }
    }
}
