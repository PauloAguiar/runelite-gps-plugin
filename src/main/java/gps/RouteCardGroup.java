package gps;

import java.util.*;
import java.util.function.ToIntFunction;
import lombok.RequiredArgsConstructor;
import static gps.transport.TransportType.*;

/** One sidebar card. Both original route indexes remain selectable when a spell and tablet share the trip. */
@RequiredArgsConstructor final class RouteCardGroup {
    private final int first;
    private final String teleport;
    private int alternate = -1;

    int firstIndex() { return first; }
    int alternateIndex() { return alternate; }
    String label() { return alternate < 0 ? null : teleport; }

    static List<RouteCardGroup> of(List<RouteOption> routes, Map<TeleportMethod, MethodAvailability> unavailable,
        ToIntFunction<RouteOption> preference) {
        List<RouteCardGroup> cards = new ArrayList<>();
        for (int i = 0; i < routes.size(); i++) {
            RouteOption next = routes.get(i);
            String name = teleportName(next);
            RouteCardGroup match = null;
            if (name != null) {
                for (RouteCardGroup card : cards) {
                    if (card.alternate < 0 && name.equalsIgnoreCase(card.teleport)
                        && sameTrip(routes.get(card.first), next, unavailable, preference)) {
                        match = card;
                        break;
                    }
                }
            }
            if (match == null) cards.add(new RouteCardGroup(i, name));
            else match.alternate = i;
        }
        return cards;
    }

    private static String teleportName(RouteOption route) {
        if (route.getMethods().size() != 1 || route.isRoundTrip() || route.isViaBank() || route.methodEdgeAt(0) < 0) return null;
        TeleportMethod method = route.getMethods().get(0);
        String name = method.getDisplayInfo();
        if (name == null) return null;
        String suffix;
        if (method.getType() == TELEPORTATION_SPELL) suffix = " Teleport";
        else if (method.getType() == TELEPORTATION_ITEM) suffix = " tablet";
        else return null;
        String[] parts = name.split(": ", 2);
        String base = parts[0];
        if (!base.endsWith(suffix)) return null;
        return base.substring(0, base.length() - suffix.length()) + " teleport" + (parts.length == 1 ? "" : " to " + parts[1]);
    }

    private static boolean sameTrip(RouteOption first, RouteOption next, Map<TeleportMethod, MethodAvailability> unavailable,
        ToIntFunction<RouteOption> preference) {
        TeleportMethod a = first.getMethods().get(0), b = next.getMethods().get(0);
        return a.getType() != b.getType() && a.getDestination() == b.getDestination()
            && unavailable.get(a) == unavailable.get(b)
            && first.isUsableNow() == next.isUsableNow() && first.isOncePacked() == next.isOncePacked()
            && preference.applyAsInt(first) == preference.applyAsInt(next) && first.sameItinerary(next);
    }
}
