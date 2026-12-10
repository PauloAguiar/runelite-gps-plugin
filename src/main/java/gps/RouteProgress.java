package gps;

import gps.pathfinder.*;
import java.util.*;
import lombok.RequiredArgsConstructor;

/**
 * Pure route-progress selection: which path index the player has honestly reached. Extracted from
 * the directions overlay so the maze rules are unit-testable.
 * <p>
 * Straight-line proximity is wall-blind — standing one tile OUTSIDE a wall used to snap progress
 * onto an unreachable path tile, and maze corridors that double back within a few tiles teleported
 * the marker across walls. Eligibility is therefore based on WALKING distance (a small bounded BFS
 * through the collision map around the player): a candidate tile must be genuinely walkable-to in
 * roughly its straight-line distance, or it doesn't count. When no collision map is available yet,
 * the legacy straight-line rules apply unchanged.
 */
final class RouteProgress {
    /** Max index drift per update for near-line matches (honest travel, not teleports). */
    static final int STEP_WINDOW = 8;
    /** Max straight-line distance for near-line matches. */
    static final int NEAR_DISTANCE = 10;
    /** Walking may exceed the straight line by this much before a match reads as through-a-wall. */
    static final int REACH_SLACK = 2;
    /** BFS radius: the largest walking distance any eligibility rule can accept. */
    static final int REACH_RADIUS = NEAR_DISTANCE + REACH_SLACK;

    /** A selection: the reached path index and the walking distance to it (for the ETA). */
    @RequiredArgsConstructor static final class Result {
        final int index;
        final int distance;

    }

    /**
     * Walking distances (in steps, diagonals allowed) from the player to every tile within
     * {@code radius} steps, honouring walls via {@link CollisionMap#canStep}. Null when no map is
     * available (callers fall back to straight-line rules).
     */
    static Map<Integer, Integer> walkDistances(CollisionMap map, int fromPacked, int radius) {
        return map == null ? null : walkDistances(fromPacked, radius, map::canStep);
    }

    /** Flood the loaded walking graph once; the caller supplies its collision rules. */
    static Map<Integer, Integer> walkDistances(int start, int radius, java.util.function.BiPredicate<Integer, Integer> canStep) {
        Map<Integer, Integer> distances = new HashMap<>();
        distances.put(start, 0);
        var queue = new ArrayDeque<Integer>();
        queue.add(start);
        while (!queue.isEmpty()) {
            int tile = queue.remove();
            int steps = distances.get(tile);
            if (steps >= radius) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
                int next = WorldPointUtil.dxdy(tile, dx, dy);
                if (!distances.containsKey(next) && canStep.test(tile, next)) {
                    distances.put(next, steps + 1);
                    queue.add(next);
                }
            }
        }
        return distances;
    }

    /**
     * The path index the player has reached, or null to hold the previous estimate.
     *
     * @param path        the route's tiles
     * @param reachedIndex the previous selection (index drift is measured from here)
     * @param doorGate    first path index at/past an uncrossed door — only exact on-tile presence
     *                    counts from there on
     * @param returnGate  first index of a round trip's return leg while still outbound
     *                    ({@code Integer.MAX_VALUE} when not applicable)
     * @param playerPacked the player's tile
     * @param walk        walking distances around the player, or null for legacy straight-line rules
     */
    static Result select(List<PathStep> path, int reachedIndex, int doorGate, int returnGate,
        int playerPacked, Map<Integer, Integer> walk) {
        int best = -1;
        int bestDistance = Integer.MAX_VALUE;
        int bestOffset = Integer.MAX_VALUE;
        for (int i = 0; i < path.size(); i++) {
            if (i > returnGate) break;
            int packed = path.get(i).getPackedPosition();
            // distanceBetween is MAX_VALUE across planes, so other-plane tiles filter out here.
            int straight = WorldPointUtil.distanceBetween(packed, playerPacked);
            Integer walked = walk != null ? walk.get(packed) : null;
            int offset = Math.abs(i - reachedIndex);
            int metric = walked == null ? straight : walked;
            if (i >= doorGate) {
                if (straight != 0) continue;
            }
            else {
                // A collision map can rule out a nearby tile even when it looks close on screen.
                if (walk != null && walked == null) continue;
                if (metric > 1 && (offset > STEP_WINDOW || straight > NEAR_DISTANCE || metric > straight + REACH_SLACK)) continue;
            }
            if (metric < bestDistance || (metric == bestDistance && offset < bestOffset)) {
                best = i;
                bestDistance = metric;
                bestOffset = offset;
            }
        }
        return best < 0 ? null : new Result(best, bestDistance);
    }
}
