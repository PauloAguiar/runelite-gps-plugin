package gps;

import gps.pathfinder.TransportAvailability;
import java.util.*;
import lombok.RequiredArgsConstructor;

/** Compares planning itineraries with the transport rows the owned search actually admitted. */
@RequiredArgsConstructor final class OwnedRoutes {
    private final TransportAvailability carried;
    private final TransportAvailability withBank;
    private final RoundTripItems supplies;

    boolean withDifferentGear(RouteOption route, boolean includeMissing) {
        if (route.needsHost() || canUse(route, carried, false)) return false;
        if (!canUse(route, withBank, true)) return includeMissing;
        route.markOncePacked();
        return true;
    }

    private boolean canUse(RouteOption route, TransportAvailability availability, boolean packed) {
        var path = route.getPath();
        Set<TeleportMethod> methods = new LinkedHashSet<>(route.getBankMethods());
        var connectors = new ArrayList<>(route.getBankTransports());
        for (int i = 1; i < path.size(); i++) {
            var row = path.get(i).getTransport();
            if (row == null) continue;
            int from = path.get(i - 1).getPackedPosition();
            if (!availability.contains(from, row)) return false;
            if (packed && !carried.contains(from, row)) {
                if (route.getMethods().contains(row.method())) methods.add(row.method());
                else connectors.add(row);
            }
        }
        var stock = new RoundTripItems(supplies);
        if (stock.spend(path, packed) != null) return false;
        if (packed) {
            methods.addAll(stock.getWithdrawals());
            route.setPackingRequirements(methods, connectors);
        }
        route.applySpend(stock);
        return true;
    }
}
