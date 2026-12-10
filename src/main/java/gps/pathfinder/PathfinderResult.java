package gps.pathfinder;

import java.util.*;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter @RequiredArgsConstructor public class PathfinderResult {
    private final int start;
    private final int target;
    private final boolean reached;
    private final List<PathStep> pathSteps;
    private final int closestReachedPoint;
    /**
     * Accumulated search cost (blended walk distance + transport ticks/penalties) of the returned
     * path. Used to rank alternative routes against each other.
     */
    private final int totalCost;
    private final int nodesChecked;
    private final int transportsChecked;
    private final long elapsedNanos;
    private final PathTerminationReason terminationReason;
}
