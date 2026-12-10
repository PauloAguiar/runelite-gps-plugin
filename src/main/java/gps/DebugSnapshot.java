package gps;

import static gps.WorldPointUtil.*;
import static gps.ConfigOverrides.override;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.*;
import java.text.*;
import java.util.stream.Collectors;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.*;

/**
 * A JSON snapshot of the current routing state, written to {@code ~/.runelite/gps-debug/}:
 * everything needed to reproduce and debug the current path (routes with their full tile paths,
 * methods and edge data, mode and exclusions, player position, GPS progress state, the relevant
 * config, every non-zero varbit, and the last generation's timing). Triggered by the panel's
 * "Save debug snapshot" item; confirms via a game message. Built on the client thread.
 */
@Slf4j @RequiredArgsConstructor final class DebugSnapshot {
    private final ShortestPathPlugin plugin;

    /** Builds and writes the snapshot, CLIENT THREAD. Failures are logged, never thrown. */
    void capture() {
        try {
            File out = write(build());
            log.info("GPS debug snapshot saved to {}", out.getAbsolutePath());
            Client client = plugin.getClient();
            if (GameState.LOGGED_IN.equals(client.getGameState()))
                client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", "GPS debug snapshot saved to " + out.getAbsolutePath(), null);
        }
        catch (Exception e) {
            log.warn("Failed to capture GPS debug snapshot", e);
        }
    }

    private Map<String, Object> build() {
        Client client = plugin.getClient();
        RouteSession session = plugin.session();
        ShortestPathConfig config = plugin.getGpsConfig();
        Player local = client.getLocalPlayer();
        int playerPacked = local != null ? fromLocalInstance(client, local) : UNDEFINED;
        var view = client.getTopLevelWorldView();
        var visit = plugin.hostedHouseVisit();
        var poh = plugin.pohDetection();
        boolean menuOpen = PohNexus.menuOpen(client);
        var snapshot = fields(
            "capturedAt", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()),
            "pluginVersion", BuildInfo.pluginVersion(),
            "buildCommit", BuildInfo.buildCommit(),
            "varbitSnapshot", varbitSnapshot(client),
            "player", packedPointJson(playerPacked),
            "routesMode", String.valueOf(plugin.getRoutesMode()),
            "routeLimit", session.limit(),
            "routeCostMultiple", session.costMultiple(),
            "targetSource", plugin.getTargetSource(),
            "altStart", packedPointJson(session.lastStart()),
            "targets", session.lastTargets().stream().map(DebugSnapshot::packedPointJson).collect(Collectors.toList()),
            "userExclusions", methodKeys(plugin.getUserExclusions()),
            "bankContentsKnown", plugin.isBankContentsKnown(),
            "bankRestored", plugin.isBankRestored(),
            "pohSceneLoaded", PlayerOwnedHouse.isHouseScene(view),
            "pohMappedRoomsLoaded", PlayerOwnedHouse.houseChunksLoaded(view),
            "pohScanned", plugin.isPohScanned(),
            "pohNexusDestinations", plugin.nexusDestinations(),
            "houseVisit", visit.kind().name(),
            "pohNexusMenuOpen", menuOpen,
            "pohRescanConfirmed", poh.isConfirmed(),
            "pohRescannedThisVisit", poh.isConfirmedHere(),
            "pohRescanMessage", poh.rescanMessage(),
            "pohObeliskEnabled", plugin.configValue("usePohObelisk", Boolean.class),
            "pohDetectedFurniture", PohScanner.encode(poh.detected()),
            "pohMountedTeleportsEnabled", config.usePohMountedItems(),
            "spiritTreesSynced", plugin.isSpiritTreeSynced(),
            "spiritTreesParsedLive", plugin.spiritTreesParsedLive());
        if (visit.kind() == HostedHouseVisit.Kind.HOST) {
            snapshot.put("hostFurniture", PohScanner.encode(visit.furniture()));
            snapshot.put("hostNexusDestinations", visit.nexusRead() ? visit.names() : null);
        }
        if (menuOpen) {
            snapshot.put("pohNexusMenuDestinations", PohNexus.visibleEntries(client, InterfaceID.TelenexusTeleport.TEXT1));
            snapshot.put("pohNexusMenuExtras", PohNexus.visibleEntries(client, InterfaceID.TelenexusTeleport.EXTRAS));
            snapshot.put("pohNexusPanelExtras", plugin.nexusMenuExtras());
        }
        Map<String, Boolean> mounts = new LinkedHashMap<>();
        for (PohMount mount : PohMount.values()) mounts.put(mount.label, plugin.configValue(mount.key, Boolean.class));
        snapshot.put("pohMountsBuilt", mounts);
        if (plugin.isSpiritTreeSynced()) snapshot.put("plantedSpiritTrees", plugin.getAvailablePlantedSpiritTrees());

        // includeBankPath and useTeleportationItems are omitted: the Owned/All mode forces them
        // (see PathfinderConfig.refresh), so their config value is overridden and misleading;
        // routesMode above is the effective control.
        snapshot.put("config", fields(
            "avoidWilderness", override("avoidWilderness", config.avoidWilderness()),
            "costBankPickup", override("costBankPickup", config.costBankPickup()),
            "defaultRouteCount", override("defaultRouteCount", config.defaultRouteCount())));

        RouteOption displayed = plugin.getDisplayedRoute();
        List<RouteOption> routes = session.routes();
        snapshot.put("displayedRouteIndex", displayed != null ? routes.indexOf(displayed) : -1);
        List<Object> routesJson = new ArrayList<>();
        for (var route : routes) routesJson.add(routeJson(route));
        snapshot.put("routes", routesJson);
        Map<String, Object> timing = generationTiming(plugin.altRoutesService());
        if (timing != null) snapshot.put("altGenTiming", timing);
        if (displayed != null) {
            snapshot.put("directions", stepsJson(plugin.getRouteDirections(displayed)));
            RouteDirectionsOverlay overlay = plugin.routeDirectionsOverlay();
            snapshot.put("progress", fields(
                "reachedIndex", overlay.getReachedIndex(),
                "liveRemainingTicks", overlay.getLiveRemainingTicks(),
                "speedTilesPerSecond", overlay.getSpeedTilesPerSecond()));
        }
        return snapshot;
    }

    /**
     * Every non-zero varbit, for identifying state-dependent transport gates (mushtree discovery,
     * balloon route unlocks): capture before and after the in-game action and diff the two files;
     * the flipped id is the gate. A few thousand entries, debug-file-sized only.
     */
    private static Map<String, Integer> varbitSnapshot(Client client) {
        Map<String, Integer> varbits = new LinkedHashMap<>();
        for (int id = 0; id <= 32767; id++) {
            try {
                int value = client.getVarbitValue(id);
                if (value != 0) varbits.put(Integer.toString(id), value);
            }
            catch (Exception ignored) {
                // Unknown varbit ids past the cache's definitions: skip.
            }
        }
        return varbits;
    }

    private Map<String, Object> routeJson(RouteOption route) {
        var routeJson = fields(
            "totalCost", route.getTotalCost(),
            "rawCost", route.getRawCost(),
            "reached", route.isReached(),
            "viaBank", route.isViaBank(),
            "oncePacked", route.isOncePacked(),
            "usableNow", route.isUsableNow(),
            "methods", methodKeys(route.getMethods()),
            "methodEdgeIndexes", route.getMethodEdgeIndexes(),
            "methodDurations", route.getMethodDurations(),
            "walkBeforeSteps", route.getWalkBeforeSteps(),
            "trailingWalkSteps", route.getTrailingWalkSteps());
        List<Integer> packedPath = new ArrayList<>(route.getPath().size());
        List<Integer> bankFlips = new ArrayList<>();
        for (int i = 0; i < route.getPath().size(); i++) {
            packedPath.add(route.getPath().get(i).getPackedPosition());
            if (route.getPath().get(i).isBankVisited() && (i == 0 || !route.getPath().get(i - 1).isBankVisited()))
                bankFlips.add(i);
        }
        routeJson.put("packedPath", packedPath);
        routeJson.put("bankVisitedFrom", bankFlips);
        // Fresh directions build per route, timed: the dashboard renders the step list for every
        // route and charts how long step derivation takes.
        long buildStart = System.nanoTime();
        List<RouteDirections.Step> routeSteps = RouteDirections.build(plugin, route);
        routeJson.put("directionsBuildMicros", (System.nanoTime() - buildStart) / 1_000);
        routeJson.put("directions", stepsJson(routeSteps));
        return routeJson;
    }

    /** The last generation's timing and per-search profiles (slowest first), or null when none ran. */
    private static Map<String, Object> generationTiming(AlternativeRoutesService service) {
        long[] genTiming = service != null ? service.getLastTimingSummary() : null;
        if (genTiming == null) return null;
        var timingJson = fields(
            "wallMs", genTiming[0],
            "clientMs", genTiming[1],
            "rebuildMs", genTiming[2],
            "searchCpuMs", genTiming[3],
            "searches", genTiming[4]);
        if (genTiming.length > 5) timingJson.put("fieldMs", genTiming[5]);
        // Which searches the time went to and how much each explored (a flat A* heuristic shows
        // up as a huge node count).
        List<Object> searchDetails = new ArrayList<>();
        for (var r : service.getLastSearchRecords()) {
            searchDetails.add(fields(
                "label", r.label,
                "cpuMs", r.cpuMs,
                "cost", r.resultCost,
                "reached", r.reached,
                "termination", r.termination,
                "nodes", r.nodesChecked,
                "transports", r.transportsChecked,
                "capped", r.capped,
                "astar", r.astar));
        }
        timingJson.put("searchDetails", searchDetails);
        return timingJson;
    }

    private File write(Map<String, Object> snapshot) throws IOException {
        var dir = new File(RuneLite.RUNELITE_DIR, "gps-debug");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        var out = new File(dir, "gps-capture-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + ".json");
        Gson gson = plugin.gson().newBuilder().setPrettyPrinting().create();
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8)) {
            gson.toJson(snapshot, writer);
        }
        return out;
    }

    /** A method's identity as the dashboard reads it: type, display info, destination. */
    private static List<String> methodKeys(Collection<TeleportMethod> methods) {
        return methods.stream().map(m -> m.getType() + "|" + m.getDisplayInfo() + "|" + m.getDestination())
            .collect(Collectors.toList());
    }

    /** Debug files retain field order and can contain nulls. */
    private static Map<String, Object> fields(Object... pairs) {
        var row = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) row.put((String) pairs[i], pairs[i + 1]);
        return row;
    }

    /** The directions as JSON rows: text, indexes, ticks and the step kind flags. */
    static List<Object> stepsJson(List<RouteDirections.Step> steps) {
        List<Object> stepsJson = new ArrayList<>();
        for (var step : steps) {
            stepsJson.add(fields(
                "text", step.getText(),
                "startIndex", step.getStartIndex(),
                "endIndex", step.getEndIndex(),
                "ticks", step.getTicks(),
                "transport", step.isTransport(),
                "door", step.isDoor(),
                "obstacle", step.isObstacle()));
        }
        return stepsJson;
    }

    /** A packed point as {packed, x, y, plane}, or null when undefined. */
    static Map<String, Object> packedPointJson(int packed) {
        if (packed == UNDEFINED) return null;
        return fields(
            "packed", packed,
            "x", unpackWorldX(packed),
            "y", unpackWorldY(packed),
            "plane", unpackWorldPlane(packed));
    }
}
