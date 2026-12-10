package gps.pathfinder;

import gps.transport.Transport;
import gps.transport.parser.VarRequirement;

import java.util.*;

import gps.*;

/**
 * Structure-of-Arrays store for pathfinding nodes.
 * <p>
 * The previous design allocated one {@link Object} per explored tile (a {@code Node} or
 * {@code TransportNode}). Heavy searches explore hundreds of thousands of tiles, so this produced
 * hundreds of thousands of live objects, each carrying a ~16-byte header plus several object
 * references (issue #491). Here every node is instead an {@code int} index into parallel primitive
 * arrays, so a whole search holds only a handful of arrays regardless of how many nodes it visits.
 * <p>
 * The fields packed per node are: packed world position, the index of the previous node
 * ({@link #NO_NODE} for the start), accumulated cost, a set of boolean flags, and the
 * {@link AbstractNodeKind} ordinal for abstract nodes. The priority-queue ordering key is
 * EXACTLY the accumulated cost plus (in A* mode) a consistent heuristic — never anything else:
 * any ordering-only term breaks the first-settle-is-optimal invariant the searches rely on.
 * <p>
 * <strong>Threading.</strong> The search runs on a single worker thread, but the render thread
 * reads the partial path while the search is still running (progressive rendering via
 * {@code Pathfinder.getPath()}). Node data is write-once and is published to the render thread by
 * the single volatile {@code Pathfinder.bestLastNode} handoff rather than by marking these arrays
 * {@code volatile} (which would cripple the hot loop, see the field comment). The chain walks
 * ({@link #getPathSteps} / {@link #getClosestTilePosition}) snapshot the page tables into locals
 * and tolerate an index that is out of bounds or released. This means a walk concurrent with a
 * grow/release can never throw; at worst it yields a one-frame-stale path.
 * <p>
 * <strong>Paging.</strong> Storage is paged (fixed {@link #PAGE_SIZE} nodes per page): growing
 * allocates one more page per array and never copies the nodes already written. The flat
 * design grew by 50% with Arrays.copyOf, which for a two-million-node search copied ~36 MB
 * a dozen times and then released it all - hundreds of megabytes of garbage per generation
 * (plan step N2; SearchAllocationTest measures bytes per settled node).
 */
public class NodeGraph {
    public static final int NO_NODE = -1;

    private static final byte FLAG_BANK_VISITED = 1;       // bit0
    private static final byte FLAG_ABSTRACT = 1 << 1;      // bit1
    private static final byte FLAG_TRANSPORT = 1 << 3;     // bit3

    // Enum.values() copies on every call, so cache it for the abstractKind lookup.
    private static final AbstractNodeKind[] ABSTRACT_KINDS = AbstractNodeKind.values();

    /** Nodes per page: 16K keeps a small search at one ~300 KB page set. */
    static final int PAGE_SHIFT = 14;
    static final int PAGE_SIZE = 1 << PAGE_SHIFT;
    private static final int PAGE_MASK = PAGE_SIZE - 1;

    // One table snapshot serves every field of a path. The worker publishes completed
    // nodes through Pathfinder.bestLastNode. Growing the table retains existing Page
    // objects; release only drops the graph's reference, never clears a reader's page.
    private Page[] pages;

    private static final class Page {
        final int[] position = new int[PAGE_SIZE];
        final int[] previous = new int[PAGE_SIZE];
        final int[] cost = new int[PAGE_SIZE];
        final int[] orderCost = new int[PAGE_SIZE];
        final byte[] flags = new byte[PAGE_SIZE];
        final byte[] abstractKind = new byte[PAGE_SIZE];
        // Walk-only and untimed pages never allocate these arrays.
        Transport[] transports;
        int[] cooldowns, supplies, elapsedOverrides;

        int cooldowns(int slot) { return cooldowns == null ? 0 : cooldowns[slot]; }
    }

    private final int initialCooldowns;
    final boolean timed;
    int unitsPerTile = 1;
    JourneySupplies journey;
    private int size;
    // Optional A* heuristic; null = uninformed (Dijkstra) ordering.
    private final SearchHeuristic heuristic;

    public NodeGraph(int initialCapacity) { this(initialCapacity, null); }

    public NodeGraph(int initialCapacity, SearchHeuristic heuristic) { this(initialCapacity, heuristic, null); }

    NodeGraph(int initialCapacity, SearchHeuristic heuristic, TravelCooldowns initial) {
        initialCooldowns = TravelCooldowns.state(initial);
        timed = initial != null;
        int count = Math.max(1, (Math.max(1, initialCapacity) + PAGE_MASK) >>> PAGE_SHIFT);
        pages = new Page[count];
        Arrays.setAll(pages, i -> new Page());
        this.heuristic = heuristic;
    }

    public int size() { return size; }

    private int append(int packed, int prev, int nodeCost, byte flagBits, byte kind) {
        int id = size;
        int index = id >>> PAGE_SHIFT;
        if (index == pages.length) pages = Arrays.copyOf(pages, index + Math.max(1, index >> 1));
        Page page = pages[index];
        if (page == null) pages[index] = page = new Page();
        int slot = id & PAGE_MASK;
        if (journey != null && prev != NO_NODE) setSupplies(id, supplies(prev));
        page.position[slot] = packed;
        page.previous[slot] = prev;
        page.cost[slot] = nodeCost;
        page.orderCost[slot] = nodeCost + (heuristic == null ? 0 : heuristic.of(packed));
        page.abstractKind[slot] = kind;
        page.flags[slot] = flagBits;
        size = id + 1;
        return id;
    }

    int supplies(int id) {
        Page page = pages[id >>> PAGE_SHIFT];
        return page.supplies == null ? 0 : page.supplies[id & PAGE_MASK];
    }

    private void setSupplies(int id, int state) {
        if (state == 0) return;
        Page page = pages[id >>> PAGE_SHIFT];
        if (page.supplies == null) page.supplies = new int[PAGE_SIZE];
        page.supplies[id & PAGE_MASK] = state;
    }

    int cooldowns(int id) {
        if (id == NO_NODE) return initialCooldowns;
        return pages[id >>> PAGE_SHIFT].cooldowns(id & PAGE_MASK);
    }

    private int withCooldowns(int id, int timers) {
        if (timers != 0) {
            Page page = pages[id >>> PAGE_SHIFT];
            if (page.cooldowns == null) page.cooldowns = new int[PAGE_SIZE];
            page.cooldowns[id & PAGE_MASK] = timers;
        }
        return id;
    }

    private int finishEdge(int id, int elapsed, int score, int timers, VarRequirement gate) {
        if (elapsed != score) {
            Page page = pages[id >>> PAGE_SHIFT];
            if (page.elapsedOverrides == null) page.elapsedOverrides = new int[PAGE_SIZE];
            page.elapsedOverrides[id & PAGE_MASK] = elapsed + 1;
        }
        return withCooldowns(id, TravelCooldowns.arrive(timers, elapsed, gate));
    }

    private int costOf(int id) { return id == NO_NODE ? 0 : cost(id); }

    /**
     * The search root. Carries no previous node and zero cost.
     */
    public int createStart(int packedPosition) { return withCooldowns(append(packedPosition, NO_NODE, 0, (byte) 0, (byte) 0), initialCooldowns); }

    /**
     * A concrete walkable tile. Travel cost is the walking distance from the previous node, but
     * only when the previous node is itself a tile (mirrors the old {@code Node.cost}); reaching a
     * tile from an abstract node adds no travel cost. {@code extraCost} is a one-off surcharge on this
     * edge (used to charge the bank-pickup penalty on the step that first enters the banked state).
     * The edge is clamped at free: configured weights may be negative (favoring), but a negative-cost
     * edge would break the search's Dijkstra invariant.
     */
    public int createTile(int packedPosition, int previous, boolean bankVisited, int extraCost) {
        int travelTime = (previous != NO_NODE && isTile(previous))
            ? unitsPerTile * WorldPointUtil.distanceBetween(packedPosition(previous), packedPosition) : 0;
        byte flagBits = bankVisited ? FLAG_BANK_VISITED : 0;
        int score = Math.max(0, travelTime + extraCost);
        int id = append(packedPosition, previous, costOf(previous) + score, flagBits, (byte) 0);
        boolean pickup = travelTime == 0 && previous != NO_NODE && bankVisited && !bankVisited(previous);
        return finishEdge(id, pickup ? CostUnits.BANK_WITHDRAW : score, score, cooldowns(previous), null);
    }

    /**
     * A transport destination tile. Cost is the previous cost plus the transport's travel time (in
     * {@link CostUnits}) and any additional configured cost; there is no walking-distance term
     * (mirrors the old {@code TransportNode}). The edge is clamped at free: a negative configured
     * weight can make a transport free but never cheaper than free (Dijkstra needs non-negative edges).
     */
    public int createTransport(int packedPosition, int previous, int travelTime, int additionalCost, boolean bankVisited) {
        byte flagBits = FLAG_TRANSPORT;
        if (bankVisited) flagBits |= FLAG_BANK_VISITED;
        int score = Math.max(0, travelTime + additionalCost);
        int id = append(packedPosition, previous, costOf(previous) + score, flagBits, (byte) 0);
        return finishEdge(id, travelTime, score, cooldowns(previous), null);
    }

    int createTransport(Transport transport, int previous, int additionalCost, boolean bankVisited) {
        return createTransport(transport, previous, additionalCost, bankVisited, null);
    }

    int createTransport(Transport transport, int previous, int additionalCost, boolean bankVisited, VarRequirement timer) {
        return createTransport(transport, previous, additionalCost, bankVisited, timer, 0);
    }

    int createTransport(Transport transport, int previous, int additionalCost, boolean bankVisited, VarRequirement timer, int approach) {
        int state = this.journey == null ? 0 : this.journey.after(supplies(previous), transport, bankVisited);
        if (state < 0) return NO_NODE;
        int timers = cooldowns(previous);
        int wait = CostUnits.fromTicks(TravelCooldowns.waitTicks(timers, timer));
        int journey = CostUnits.fromTicks(transport.getDuration());
        int edgeCost = approach + wait + Math.max(0, journey + additionalCost);
        byte flags = (byte) (FLAG_TRANSPORT | (bankVisited ? FLAG_BANK_VISITED : 0));
        int id = append(transport.getDestination(), previous, costOf(previous) + edgeCost, flags, (byte) 0);
        finishEdge(id, approach + wait + journey, edgeCost, timers, timer);
        Page page = pages[id >>> PAGE_SHIFT];
        if (page.transports == null) page.transports = new Transport[PAGE_SIZE];
        page.transports[id & PAGE_MASK] = transport;
        setSupplies(id, state);
        return id;
    }

    /**
     * An abstract search-state node (global teleports). Has no world position and inherits the
     * previous node's cost (mirrors the old {@code Node.abstractNode}). {@code extraCost} is a one-off
     * surcharge (the bank-pickup penalty when this abstract state is first entered via a bank tile), so
     * global teleports expanded from it inherit the penalty. Clamped at free like every other edge.
     */
    public int createAbstract(AbstractNodeKind abstractKind, int previous, boolean bankVisited, int extraCost) {
        byte flagBits = FLAG_ABSTRACT;
        if (bankVisited) flagBits |= FLAG_BANK_VISITED;
        return withCooldowns(append(WorldPointUtil.UNDEFINED, previous, costOf(previous) + Math.max(0, extraCost), flagBits,
            (byte) abstractKind.ordinal()), cooldowns(previous));
    }

    public int packedPosition(int id) { return pages[id >>> PAGE_SHIFT].position[id & PAGE_MASK]; }

    public int previous(int id) { return pages[id >>> PAGE_SHIFT].previous[id & PAGE_MASK]; }

    public int cost(int id) { return pages[id >>> PAGE_SHIFT].cost[id & PAGE_MASK]; }

    /**
     * The precomputed priority-queue key: the accumulated cost plus the A* heuristic value when
     * one is attached (equal to {@link #cost} otherwise).
     */
    public int orderCost(int id) { return pages[id >>> PAGE_SHIFT].orderCost[id & PAGE_MASK]; }

    public boolean bankVisited(int id) { return (pages[id >>> PAGE_SHIFT].flags[id & PAGE_MASK] & FLAG_BANK_VISITED) != 0; }

    public boolean isTile(int id) { return (pages[id >>> PAGE_SHIFT].flags[id & PAGE_MASK] & FLAG_ABSTRACT) == 0; }

    public boolean isAbstract(int id) { return !isTile(id); }

    public boolean isTransport(int id) { return (pages[id >>> PAGE_SHIFT].flags[id & PAGE_MASK] & FLAG_TRANSPORT) != 0; }

    public AbstractNodeKind abstractKind(int id) {
        return ABSTRACT_KINDS[pages[id >>> PAGE_SHIFT].abstractKind[id & PAGE_MASK]];
    }

    private static Page readablePage(Page[] snapshot, int id) {
        int page = id >>> PAGE_SHIFT;
        return snapshot != null && page < snapshot.length ? snapshot[page] : null;
    }

    /**
     * Walks the previous chain from {@code id} to the start, collecting the tile nodes (abstract
     * nodes are skipped) into an ordered list of path steps.
     * <p>
     * Safe to call from the render thread during the search: the page tables are snapshotted into
     * locals and the walk is bounds-tolerant, so a concurrent grow or {@link #release()} yields an
     * empty or one-frame-stale result rather than throwing.
     */
    public List<PathStep> getPathSteps(int id) {
        Page[] snapshot = pages;
        List<PathStep> pathSteps = new ArrayList<>();
        Page page;
        while ((page = readablePage(snapshot, id)) != null) {
            int slot = id & PAGE_MASK;
            int parent = page.previous[slot];
            byte flags = page.flags[slot];
            if ((flags & FLAG_ABSTRACT) == 0) {
                Transport row = page.transports == null ? null : page.transports[slot];
                Page parentPage = readablePage(snapshot, parent);
                int elapsed = page.elapsedOverrides == null ? 0 : page.elapsedOverrides[slot];
                elapsed = elapsed == 0 ? page.cost[slot] - (parentPage == null ? 0 : parentPage.cost[parent & PAGE_MASK]) : elapsed - 1;
                int wait = 0;
                if (row != null) {
                    int state = parentPage == null ? 0 : parentPage.cooldowns(parent & PAGE_MASK);
                    if (state != 0) wait = TravelCooldowns.waitTicks(state, TravelCooldowns.timer(row));
                }
                pathSteps.add(new PathStep(page.position[slot], (flags & FLAG_BANK_VISITED) != 0,
                    page.cost[slot], (flags & FLAG_TRANSPORT) == 0, row, wait, elapsed));
            }
            id = parent;
        }
        Collections.reverse(pathSteps);
        return pathSteps;
    }

    /**
     * Walks the previous chain from {@code id} until the first tile node and returns its packed
     * position, or {@link WorldPointUtil#UNDEFINED} if none. Same threading guarantees as
     * {@link #getPathSteps}.
     */
    public int getClosestTilePosition(int id) {
        Page[] snapshot = pages;
        Page page;
        while ((page = readablePage(snapshot, id)) != null) {
            int slot = id & PAGE_MASK;
            if ((page.flags[slot] & FLAG_ABSTRACT) == 0) return page.position[slot];
            id = page.previous[slot];
        }
        return WorldPointUtil.UNDEFINED;
    }

    /**
     * Releases the backing pages once the search is finished and the final path has been
     * materialised, so the large per-search working set becomes eligible for garbage collection
     * (the old design dropped the explored {@code Node} objects the same way by clearing the
     * frontier collections). A render-thread walk in flight keeps its own local references and
     * finishes safely.
     */
    public void release() {
        pages = null;
        size = 0;
    }
}
