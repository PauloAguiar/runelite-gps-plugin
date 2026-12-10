package gps.pathfinder;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import gps.transport.Transport;

@Getter @RequiredArgsConstructor public final class PathStep {
    private final int packedPosition;
    private final boolean bankVisited;
    /**
     * The search's cumulative cost at this step, in cost units, or {@link #UNKNOWN_COST} for a
     * step not produced by a search (plan step N9: the directions overlay's ETA derives from
     * these, so it is the same number as the route card's total by construction).
     */
    private final int cost;
    // Set from the graph so stepping onto a teleport landing never counts as using the teleport.
    private final boolean walking;
    private final transient Transport transport;

    public static final int UNKNOWN_COST = -1;

    public PathStep(int packedPosition, boolean bankVisited, int cost) { this(packedPosition, bankVisited, cost, false, null); }

    public PathStep withState(boolean bank, int newCost) { return new PathStep(packedPosition, bank, newCost, walking, transport); }

    public PathStep(int packedPosition, boolean bankVisited) { this(packedPosition, bankVisited, UNKNOWN_COST); }

}
