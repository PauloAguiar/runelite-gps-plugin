package gps;

import gps.pathfinder.TransportAvailability;
import java.util.*;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;

/** Compares planning itineraries with the transport rows the owned search actually admitted. */
@RequiredArgsConstructor final class OwnedRoutes {
    private final List<RouteOption> ready;
    final RouteOption recommendation;
    private final Predicate<RouteOption> reaches;
    private final TransportAvailability carried;
    private final TransportAvailability withBank;
    private final RoundTripItems supplies;
    // A progressive update includes previously published routes again.
    private final Set<RouteOption> checked = new HashSet<>();

    List<RouteOption> rank(List<RouteOption> alternatives) {
        List<RouteOption> page = new ArrayList<>(ready);
        for (var route : alternatives) {
            if (ready.stream().anyMatch(r -> r.sameJourney(route))) continue;
            if (checked.add(route) && !route.needsHost() && !route.isOncePacked() && reaches.test(route)) {
                if (canUse(route, carried, false)) route.markUsableNow();
                else if (canUse(route, withBank, true)) route.markOncePacked();
            }
            page.add(route);
        }
        page.sort(Comparator.<RouteOption, Boolean>comparing(r -> !reaches.test(r))
            .thenComparing(r -> r != recommendation).thenComparing(r -> !r.isUsableNow())
            .thenComparing(r -> !r.isOncePacked()).thenComparing(RouteOption.BY_COST));
        showFasterPackedShortcut(page, reaches);
        return page;
    }

    /** A genuine time saving once packed is worth seeing directly after the recommendation. */
    static void showFasterPackedShortcut(List<RouteOption> routes, Predicate<RouteOption> reaches) {
        if (routes.isEmpty()) return;
        var tip = fasterIfPacked(routes, routes.get(0), reaches);
        if (tip != null) {
            routes.remove(tip);
            routes.add(1, tip);
        }
    }

    static RouteOption fasterIfPacked(List<RouteOption> routes, RouteOption primary, Predicate<RouteOption> reaches) {
        if (primary == null || !primary.isUsableNow() || !reaches.test(primary)) return null;
        return routes.stream().filter(r -> r.isOncePacked() && !r.needsHost() && r.etaSeconds() < primary.etaSeconds() && reaches.test(r))
            .min(Comparator.comparingInt(RouteOption::getRawCost)).orElse(null);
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
