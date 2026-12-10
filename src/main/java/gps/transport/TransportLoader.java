package gps.transport;

import java.util.*;

import static gps.transport.Transport.*;
import gps.*;
import gps.transport.parser.*;

public class TransportLoader {
    private static final TsvParser tsvParser = new TsvParser();

    public static void addTransportsFromContents(Map<Integer, Set<Transport>> transports, String contents, TransportType transportType,
        int radiusThreshold) {
        addRows(transports, tsvParser.parse(contents), transportType, radiusThreshold);
    }

    private static void addRows(Map<Integer, Set<Transport>> transports, List<TransportRecord> records, TransportType transportType,
        int radiusThreshold) {
        /*
         * A transport with origin A and destination B is one-way and must
         * be duplicated as origin B and destination A to become two-way.
         * Example: key-locked doors
         *
         * A transport with origin A and a missing destination is one-way,
         * but can go from origin A to all destinations with a missing origin.
         * Example: fairy ring AIQ -> <blank>
         *
         * A transport with a missing origin and destination B is one-way,
         * but can go from all origins with a missing destination to destination B.
         * Example: fairy ring <blank> -> AIQ
         *
         * Identical transports from origin A to destination A are skipped, and
         * non-identical transports from origin A to destination A can be skipped
         * by specifying a radius threshold to ignore almost identical coordinates.
         * Example: fairy ring AIQ -> AIQ
         */
        Set<Transport> transportOrigins = new HashSet<>();
        Set<Transport> transportDestinations = new HashSet<>();
        for (var record : records) {
            var transport = new Transport(record, transportType);
            int origin = transport.getOrigin(), destination = transport.getDestination();
            if (origin == destination || destination == UNDEFINED_DESTINATION) continue;
            if (origin == LOCATION_PERMUTATION) transportDestinations.add(transport);
            else if (destination == LOCATION_PERMUTATION) {
                if (origin != UNDEFINED_ORIGIN) transportOrigins.add(transport);
            }
            else transports.computeIfAbsent(origin, k -> new HashSet<>()).add(transport);
        }
        for (var origin : transportOrigins) {
            for (var destination : transportDestinations) {
                // The radius threshold prevents transport permutations from including (almost)
                // same origin and destination
                if (WorldPointUtil.distanceBetween2D(origin.getOrigin(), destination.getDestination()) > radiusThreshold) {
                    var combined = new Transport(origin, destination);
                    transports.computeIfAbsent(origin.getOrigin(), k -> new HashSet<>()).add(combined);
                }
            }
        }
    }

    public static HashMap<Integer, Set<Transport>> loadAllFromResources() {
        var transports = new HashMap<Integer, Set<Transport>>();

        for (var type : TransportType.values()) if (type.hasResourcePath())
            addRows(transports, TsvParser.resourceRecords(type.getResourcePath()), type, Objects.requireNonNullElse(type.getRadiusThreshold(), 0));

        HostedHouse.addRoutes(transports);
        internRequirements(transports);

        return transports;
    }

    /**
     * Deduplicates the requirement objects shared across the loaded transports, so identical
     * {@code TransportItems}/{@code VarRequirement} requirements point at one shared instance
     * instead of a per-transport copy (issue #491). The interning pools are local and discarded
     * once loading finishes.
     */
    private static void internRequirements(Map<Integer, Set<Transport>> transports) {
        var interner = new LoadInterner();
        Set<Transport> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var set : transports.values()) {
            for (var transport : set) {
                if (visited.add(transport)) transport.internRequirements(interner);
            }
        }
    }
}
