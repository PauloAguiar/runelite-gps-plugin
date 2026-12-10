package gps;

import gps.pathfinder.PathStep;
import gps.pathfinder.TransportAvailability;
import java.util.*;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;

/** Compares planning itineraries with the transport rows the owned search actually admitted. */
@RequiredArgsConstructor final class OwnedRoutes {
    private final RouteOption recommendation;
    private final Predicate<RouteOption> reaches;
    private final TransportAvailability carried;
    private final TransportAvailability withBank;
    private final RoundTripItems supplies;
    // A progressive update includes previously published routes again.
    private final Set<RouteOption> checked = new HashSet<>();

    List<RouteOption> rank(List<RouteOption> alternatives) {
        List<RouteOption> page = new ArrayList<>();
        if (recommendation != null) page.add(recommendation);
        for (var route : alternatives) {
            if (recommendation != null && recommendation.sameJourney(route)) continue;
            if (checked.add(route) && !route.needsHost() && !route.isOncePacked() && reaches.test(route)) {
                if (canUse(route.getPath(), carried, false)) route.markUsableNow();
                else if (canUse(route.getPath(), withBank, true)) route.markOncePacked();
            }
            page.add(route);
        }
        page.sort(Comparator.comparing(RouteOption::isUsableNow).reversed());
        showFasterPackedShortcut(page, reaches);
        return page;
    }

    /** A genuine time saving once packed is worth seeing directly after the recommendation. */
    static void showFasterPackedShortcut(List<RouteOption> routes, Predicate<RouteOption> reaches) {
        if (routes.size() < 2 || !routes.get(0).isRecommended()) return;
        int fastest = routes.get(0).etaSeconds(), best = -1;
        for (int i = 1; i < routes.size(); i++) {
            RouteOption route = routes.get(i);
            if (route.isOncePacked() && !route.needsHost() && route.etaSeconds() < fastest && reaches.test(route)) {
                fastest = route.etaSeconds();
                best = i;
            }
        }
        if (best > 1) routes.add(1, routes.remove(best));
    }

    private boolean canUse(List<PathStep> path, TransportAvailability availability, boolean packed) {
        for (int i = 1; i < path.size(); i++) {
            var row = path.get(i).getTransport();
            if (row != null && !availability.contains(path.get(i - 1).getPackedPosition(), row)) return false;
        }
        // An Everything loop can use the same consumable on both legs.
        return supplies == null || new RoundTripItems(supplies).spend(path, packed) == null;
    }
}
