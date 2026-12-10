package gps;

import java.util.*;
import lombok.RequiredArgsConstructor;
import net.runelite.api.*;
import net.runelite.api.gameval.InventoryID;

/**
 * The "report an issue" context: the routing state (mode, start, target, config, method counts,
 * carried items, detections, the routes found) as plain text the player copies BY HAND into a
 * GitHub issue. Nothing is sent anywhere by the plugin and the player sees exactly what they
 * share. Built on the client thread (item names come from the item definitions).
 */
@RequiredArgsConstructor final class IssueReport {
    private final ShortestPathPlugin plugin;

    /** The context block, CLIENT THREAD. */
    String body() {
        RouteSession session = plugin.session();
        ShortestPathConfig config = plugin.getGpsConfig();
        List<String> targets = new ArrayList<>();
        for (int target : session.lastTargets()) targets.add(pointText(target));
        var out = new Formatter(Locale.ROOT);
        format(out, "header", BuildInfo.pluginVersion(), BuildInfo.buildCommit(), plugin.getRoutesMode(),
            session.limit(), session.costMultiple(), pointText(session.lastStart()),
            targets.isEmpty() ? "(none)" : String.join("; ", targets),
            ConfigOverrides.override("avoidWilderness", config.avoidWilderness()),
            ConfigOverrides.override("costBankPickup", config.costBankPickup()));

        // Method availability at a glance: the full catalog is far too big, so counts per status
        // plus the user's own exclusions (the part that varies by choice, usually short).
        List<TeleportMethod> catalog = plugin.teleportCatalog();
        Map<TeleportMethod, MethodAvailability> unavailable = plugin.unavailableMethods();
        if (!catalog.isEmpty()) {
            Map<MethodAvailability, Integer> counts = new EnumMap<>(MethodAvailability.class);
            for (var status : unavailable.values()) counts.merge(status, 1, Integer::sum);
            format(out, "methods", catalog.size() - unavailable.size(), catalog.size());
            counts.forEach((status, count) -> out.format(" · %s %s", count, status.name().toLowerCase(Locale.ROOT).replace('_', ' ')));
            out.format("\n");
        }
        Set<TeleportMethod> userExclusions = plugin.getUserExclusions();
        if (!userExclusions.isEmpty()) {
            List<String> excluded = new ArrayList<>();
            for (var method : userExclusions) excluded.add(method.routeLabel());
            Collections.sort(excluded);
            int cap = Math.min(excluded.size(), 10);
            format(out, "excluded", String.join("; ", excluded.subList(0, cap)));
            if (excluded.size() > cap) out.format(" … %s more", excluded.size() - cap);
            out.format("\n");
        }
        // What the player carries decides the Owned modes' teleports, so name it (user-reviewed
        // before submitting: they can trim anything they would rather not share).
        Client client = plugin.getClient();
        String poh = PohScanner.encode(plugin.pohDetection().detected());
        List<RouteOption> routes = session.routes();
        format(out, "account", itemNames(client, InventoryID.WORN), itemNames(client, InventoryID.INV),
            plugin.isBankContentsKnown(), plugin.isBankRestored() ? " (restored from previous session)" : "",
            plugin.isPohScanned(), poh == null ? "" : " (" + poh + ")", plugin.isSpiritTreeSynced(),
            plugin.spiritTreesParsedLive() ? " (live)" : "", routes.size());
        int shown = Math.min(routes.size(), 12);
        for (int i = 0; i < shown; i++) {
            RouteOption route = routes.get(i);
            format(out, "route", i, route.getTotalCost(), route.isReached() ? "" : " (closest)", methodSummary(route));
        }
        if (routes.size() > shown) format(out, "more", routes.size() - shown);
        format(out, "footer");
        return out.toString();
    }

    private static void format(Formatter out, String section, Object... values) {
        out.format(ResourceBundle.getBundle("gps.issue-report").getString(section), values);
    }

    /**
     * The names of the items in a container, stacks as "xN", duplicates collapsed, CLIENT THREAD
     * (item definitions). "(empty)" when nothing is carried, "(unknown)" when not logged in.
     */
    static String itemNames(Client client, int inventoryId) {
        ItemContainer container = client.getItemContainer(inventoryId);
        if (container == null) return "(unknown)";
        Map<String, Integer> names = new LinkedHashMap<>();
        for (var item : container.getItems()) {
            if (item == null || item.getId() <= 0) continue;
            String name;
            try {
                ItemComposition definition = client.getItemDefinition(item.getId());
                name = definition != null ? definition.getName() : "item " + item.getId();
            }
            catch (RuntimeException e) {
                name = "item " + item.getId();
            }
            names.merge(name, Math.max(1, item.getQuantity()), Integer::sum);
        }
        if (names.isEmpty()) return "(empty)";
        List<String> parts = new ArrayList<>(names.size());
        for (var entry : names.entrySet())
            parts.add(entry.getValue() > 1 ? entry.getKey() + " x" + entry.getValue() : entry.getKey());
        return String.join(", ", parts);
    }

    /** A packed point as "x, y, plane", or "(none)" when undefined. */
    static String pointText(int packed) {
        if (packed == WorldPointUtil.UNDEFINED) return "(none)";
        return WorldPointUtil.unpackWorldX(packed) + ", " + WorldPointUtil.unpackWorldY(packed)
            + ", " + WorldPointUtil.unpackWorldPlane(packed);
    }

    /** A route's methods joined with " + ", or "walk" when it has none. */
    static String methodSummary(RouteOption route) {
        if (route.getMethods().isEmpty()) return "walk";
        List<String> parts = new ArrayList<>();
        for (var method : route.getMethods()) parts.add(method.routeLabel());
        return String.join(" + ", parts);
    }
}
