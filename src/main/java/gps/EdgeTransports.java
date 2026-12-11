package gps;

import gps.pathfinder.*;
import gps.transport.*;
import java.util.*;

/** Resolves the chosen transport for a displayed path, with a coordinate fallback for older paths. */
final class EdgeTransports {
    /**
     * The transports that ride the edge from {@code current} to {@code next}: the local ones
     * from the current tile plus the anywhere-teleports landing on the next, filtered while
     * collecting because this runs per edge per frame. A same-plane adjacent edge is a plain
     * walking step, so no teleport is hinted on it; a teleport whose type shares destinations
     * with a local type (the quetzal whistle and the quetzal) is dropped when that local type is
     * on the edge, or when the edge is within the shared type's radius (the path is walking to
     * the landing site, not teleporting there).
     */
    static Set<Transport> forEdge(PathfinderConfig config, PathStep current, PathStep next) {
        if (current == null || next == null) return Set.of();
        boolean bankVisited = current.isBankVisited() || next.isBankVisited();
        int origin = current.getPackedPosition();
        int landing = next.getPackedPosition();
        Set<Transport> stepTransports = new HashSet<>();
        collectLandings(config.getTransportsPacked(bankVisited).getOrDefault(origin, TransportAvailability.EMPTY_TRANSPORTS), landing, stepTransports);
        collectLandings(config.getUsableTeleports(bankVisited), landing, stepTransports);
        Set<TransportType> localTypes = EnumSet.noneOf(TransportType.class);
        for (var t : stepTransports) {
            if (t.getOrigin() != Transport.UNDEFINED_ORIGIN && t.getType() != null) localTypes.add(t.getType());
        }
        int edgeDistance = WorldPointUtil.distanceBetween2D(origin, landing);
        boolean adjacent = WorldPointUtil.distanceBetween(origin, landing) <= 1;
        stepTransports.removeIf(t -> {
            if (t.getOrigin() != Transport.UNDEFINED_ORIGIN || t.getType() == null) return false;
            if (adjacent) return true;
            TransportType sharedType = t.getType().sharesDestinationsWith();
            if (sharedType == null) return false;
            return localTypes.contains(sharedType)
                || (sharedType.getRadiusThreshold() != null && edgeDistance <= sharedType.getRadiusThreshold());
        });
        return stepTransports;
    }

    private static void collectLandings(Transport[] rows, int landing, Set<Transport> matches) {
        for (var row : rows) if (row.getDestination() == landing) matches.add(row);
    }

    /**
     * The transports of a rendered edge of {@code route}: on a method edge the route's own method
     * only, from {@link #forEdge}'s usable set when it carries it, else resolved against every
     * transport; on a walking edge the usable set, or the route's bank-gated connector there (a
     * bush cut with a banked machete). Two reasons not to hand back the usable set as it is: it
     * lists every teleport landing on the tile (Lumbridge Home Teleport beside the Lumbridge
     * Teleport spell the route cast, both labelled on the ground), and it follows the config's
     * legacy item rule (permanent items only by default) and never the bank, not the mode that
     * generated the route, so a charged glory, or a staff the route withdraws at a bank, is
     * missing from it and the step would resolve to nothing.
     */
    static Set<Transport> forRouteEdge(PathfinderConfig config, RouteOption route, PathStep current, PathStep next) {
        if (current == null || next == null) return Set.of();
        if (route == null) return forEdge(config, current, next);
        if (next.getTransport() != null) return Set.of(next.getTransport());
        if (next.isWalking()) return Set.of();
        Set<Transport> usable = forEdge(config, current, next);
        TeleportMethod method = methodOf(route, current, next);
        if (method == null) {
            if (usable.isEmpty())
                for (var connector : route.getBankTransports())
                    if (connector.getOrigin() == current.getPackedPosition() && connector.getDestination() == next.getPackedPosition())
                        return Set.of(connector);
            return usable;
        }
        Set<Transport> own = new HashSet<>();
        for (var transport : usable)
            if (method.equals(transport.method())) own.add(transport);
        if (!own.isEmpty()) return own;
        // Rows sharing the method (a spell and its Spellbook Swap twin) differ only in their varbits:
        // keep the ones the player's current values allow, so the cue does not ask for a swap on the
        // book the spell is cast from.
        Set<Transport> allowed = new HashSet<>();
        for (var transport : config.getAllTransports())
            if (transport.getDestination() == next.getPackedPosition()
                && (transport.getOrigin() == Transport.UNDEFINED_ORIGIN || transport.getOrigin() == current.getPackedPosition())
                && method.equals(transport.method())) {
                own.add(transport);
                if (!config.varbitChecks(transport) && !config.varPlayerChecks(transport)) allowed.add(transport);
            }
        if (!allowed.isEmpty()) return allowed;
        return own.isEmpty() ? usable : own;
    }

    /** The route's method riding the edge between the two steps, or null when the edge is walking. */
    private static TeleportMethod methodOf(RouteOption route, PathStep current, PathStep next) {
        List<PathStep> path = route.getPath();
        for (int m = 0; m < route.getMethods().size(); m++) {
            int edge = route.methodEdgeAt(m);
            if (edge >= 0 && path.get(edge).getPackedPosition() == next.getPackedPosition()
                && path.get(edge - 1).getPackedPosition() == current.getPackedPosition())
                return route.getMethods().get(m);
        }
        return null;
    }

    /** The step after {@code index}, or null at the end of the path. */
    static PathStep nextStep(List<PathStep> path, int index) {
        if (path == null || index < 0 || index + 1 >= path.size()) return null;
        return path.get(index + 1);
    }
}
