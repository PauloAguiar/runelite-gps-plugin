package gps;

import java.util.*;
import java.util.function.ToIntFunction;
import lombok.RequiredArgsConstructor;
import static gps.transport.TransportType.*;

/** One sidebar card. Both original routes remain selectable when a spell and tablet share the trip. */
@RequiredArgsConstructor final class RouteCardGroup {
    final RouteOption first;
    String label;
    RouteOption alternate;
    int methodIndex;

    boolean contains(RouteOption route) { return route != null && (route == first || route == alternate); }

    static List<RouteCardGroup> of(List<RouteOption> routes, Map<TeleportMethod, MethodAvailability> unavailable,
        ToIntFunction<RouteOption> preference) {
        List<RouteCardGroup> cards = new ArrayList<>();
        for (RouteOption next : routes) {
            boolean paired = false;
            for (RouteCardGroup card : cards) {
                if (card.pair(next, unavailable, preference)) {
                    paired = true;
                    break;
                }
            }
            if (!paired) cards.add(new RouteCardGroup(next));
        }
        return cards;
    }

    private static String teleportName(TeleportMethod method) {
        String name = method.getDisplayInfo();
        if (name == null) return null;
        String suffix;
        if (method.getType() == TELEPORTATION_SPELL) suffix = " Teleport";
        else if (method.getType() == TELEPORTATION_ITEM) suffix = " tablet";
        else return null;
        String house = method.getType() == TELEPORTATION_SPELL ? "Teleport to House (" : "Teleport to House tablet (";
        if (name.equals(house + "Inside)")) return "Teleport to House (Inside)";
        if (name.startsWith(house + "Outside") && name.endsWith(")")) return "Teleport to House (Outside)";
        String[] parts = name.split(": ", 2);
        String base = parts[0];
        if (!base.endsWith(suffix)) return null;
        return base.substring(0, base.length() - suffix.length()) + " teleport" + (parts.length == 1 ? "" : " to " + parts[1]);
    }

    private boolean pair(RouteOption next, Map<TeleportMethod, MethodAvailability> unavailable, ToIntFunction<RouteOption> preference) {
        var methods = first.getMethods();
        if (alternate != null || first.isRoundTrip() || next.isRoundTrip() || methods.size() != next.getMethods().size()
            || first.isViaBank() != next.isViaBank() || first.isUsableNow() != next.isUsableNow() || first.isOncePacked() != next.isOncePacked()
            || !first.getBankTransports().equals(next.getBankTransports())) return false;
        String name = null;
        int index = -1;
        for (int i = 0; i < methods.size(); i++) {
            var a = methods.get(i);
            var b = next.getMethods().get(i);
            int edge = first.methodEdgeAt(i);
            if (edge < 0 || edge != next.methodEdgeAt(i) || first.getBankMethods().contains(a) != next.getBankMethods().contains(b)) return false;
            if (a.equals(b)) {
                // Keep the exact transport variant (charges, requirements, note) on every shared leg.
                if (first.getPath().get(edge).getTransport() != next.getPath().get(edge).getTransport()) return false;
            }
            else {
                if (index >= 0 || a.getType() == b.getType() || a.getDestination() != b.getDestination()
                    || unavailable.get(a) != unavailable.get(b)) return false;
                name = teleportName(a);
                if (name == null || !name.equalsIgnoreCase(teleportName(b))) return false;
                index = i;
            }
        }
        if (index < 0 || preference.applyAsInt(first) != preference.applyAsInt(next) || !first.sameItinerary(next)) return false;
        alternate = next;
        methodIndex = index;
        label = name;
        return true;
    }
}
