package gps;

import java.util.Map;
import java.util.List;
import static gps.WorldPointUtil.UNDEFINED;
import java.util.Set;
import lombok.Getter;
import lombok.experimental.Accessors;
import net.runelite.api.gameval.InterfaceID;
import static net.runelite.api.gameval.ItemID.*;
import net.runelite.client.util.Text;

/** Client-thread visit evidence. Only immutable values are published to the Swing sidebar. Nothing here is persisted. */
@Getter @Accessors(fluent = true)
final class HostedHouseVisit {
    enum Kind { OUTSIDE, UNKNOWN, OWN, HOST }

    private volatile Kind kind = Kind.OUTSIDE;
    private volatile boolean enabled, eligible, scanning, nexusRead, currentEligible;
    private volatile PohScanner.Detected furniture;
    private volatile List<String> names = List.of();
    private volatile Set<Integer> slots = Set.of();
    private volatile String message;
    private Kind expected;
    private int entrance = UNDEFINED, expectedEntrance = UNDEFINED, dialogueEntrance = UNDEFINED;
    private int expires, portalDialogueUntil = -1, lastSampleTick;
    private volatile boolean definiteGuest;
    private volatile boolean useThisHost = true;
    private boolean dirty;
    private PohDetectionService.StableScan scan;
    private volatile long generation;

    void eligibility(boolean allowed) {
        if (eligible != allowed) {
            eligible = allowed;
            dirty = true;
            if (!allowed) enable(false);
        }
    }

    void currentEligible(boolean value) {
        if (currentEligible != value) {
            currentEligible = value;
            dirty = true;
        }
    }

    void enable(boolean value) {
        if (enabled != value) {
            enabled = value;
            dirty = true;
        }
    }

    void useThisHost(boolean value) {
        useThisHost = value;
        dirty = true;
    }

    void expect(Kind next, int tick) {
        expected = next;
        expectedEntrance = UNDEFINED;
        expires = tick + 12;
    }

    void clicked(int widget, int object, int item, String option, String target, int tick, boolean insideDefault, Map<Integer, Integer> portals, int interaction) {
        String verb = normalize(option);
        // Examining a widget item leaves the queued world interaction in place.
        if (widget > 0xffff && verb.equals("examine")) return;
        String name = normalize(target);
        expected = null;
        int portal = portals.getOrDefault(object, UNDEFINED);
        // Across the nine estate portals every loaded footprint lies within three tiles of its walk-up origin.
        boolean atPortal = name.equals("portal") && portal != UNDEFINED && WorldPointUtil.distanceBetween(portal, interaction) <= 3;
        if (atPortal && verb.equals("enter")) {
            portalDialogueUntil = tick + 50;
            dialogueEntrance = portal;
        }
        else if (widget >>> 16 == InterfaceID.CHATMENU && tick <= portalDialogueUntil) {
            if (name.contains("your house")) expect(Kind.OWN, tick);
            else if (name.contains("friend") && name.contains("house")) {
                expect(Kind.HOST, tick);
                expectedEntrance = dialogueEntrance;
            }
            portalDialogueUntil = -1;
            return;
        }
        else portalDialogueUntil = -1;
        boolean homeTeleport = item == POH_TABLET_TELEPORTTOHOUSE || name.equals("teleport to house");
        boolean board = (widget >>> 16 == InterfaceID.POH_BOARD && verb.equals("enter house"))
            || (name.equals("house advertisement") && verb.equals("visit-last"));
        if (board || atPortal && verb.equals("friend's house") || homeTeleport && verb.equals("group")) {
            expect(Kind.HOST, tick);
            if (board) {
                // Only the current town's advert can be entered. Opening the board alone proves nothing.
                for (int outside : portals.values()) {
                    if (WorldPointUtil.distanceBetween(outside, interaction) <= 8) {
                        expectedEntrance = outside;
                        break;
                    }
                }
            }
            else if (atPortal) expectedEntrance = portal;
        }
        else if ((atPortal && (verb.equals("home") || verb.equals("build mode")))
            || homeTeleport
                && (verb.equals("inside") || insideDefault && (verb.equals("break") || verb.equals("cast")))
            || widget >>> 16 == 0 && networkHome(name, verb)
            || insideDefault && capeHome(item, name, verb))
            expect(Kind.OWN, tick);
    }

    private static boolean capeHome(int item, String name, String verb) {
        return (verb.equals("tele to poh") || verb.equals("tele to house") || verb.equals("home"))
            && (item == SKILLCAPE_CONSTRUCTION || item == SKILLCAPE_CONSTRUCTION_TRIMMED
                || item == SKILLCAPE_MAX || item == SKILLCAPE_MAX_WORN
                || name.startsWith("construct. cape") || name.startsWith("construction cape") || name.startsWith("max cape"));
    }

    // Object operations carry a scene y in param1. Only the resolved destination identifies the visit.
    private static boolean networkHome(String name, String verb) {
        return name.equals("spirit tree") && verb.equals("your house")
            || name.equals("fairy ring") && (verb.equals("diq") || verb.equals("last-destination (diq)"))
            || name.equals("spiritual fairy tree") && verb.equals("ring-last-destination (diq)");
    }

    private static String normalize(String value) {
        return value == null ? "" : Text.removeTags(value).replace('\u00a0', ' ').trim().toLowerCase(java.util.Locale.ROOT);
    }

    void locate(boolean house, boolean differentMenu, boolean building, int tick) {
        if (tick > expires) expected = null;
        if (!house) {
            if (kind != Kind.OUTSIDE) leave();
            return;
        }
        if (kind == Kind.OUTSIDE) {
            kind = expected == null ? Kind.UNKNOWN : expected;
            definiteGuest = kind == Kind.HOST;
            entrance = definiteGuest ? expectedEntrance : UNDEFINED;
            expected = null;
            generation++;
            portalDialogueUntil = -1;
            dirty = true;
        }
        if (differentMenu) {
            if (!definiteGuest) dirty = true;
            definiteGuest = true;
            choose(Kind.HOST);
        }
        else if (building) choose(Kind.OWN);
    }

    void choose(Kind choice) {
        if (kind == Kind.OUTSIDE || kind == choice || choice == Kind.OWN && definiteGuest) return;
        clearScan();
        kind = choice;
        dirty = true;
    }

    void leave() {
        clearScan();
        kind = Kind.OUTSIDE;
        entrance = expectedEntrance = dialogueEntrance = UNDEFINED;
        portalDialogueUntil = -1;
        definiteGuest = false;
        dirty = true;
    }

    void reset() {
        leave();
        expected = null;
        enabled = eligible = currentEligible = false;
    }

    private void clearScan() {
        generation++;
        useThisHost = true;
        scanning = false;
        furniture = null;
        scan = null;
        message = null;
        slots = Set.of();
        names = List.of();
        nexusRead = false;
    }

    boolean consumeChange() {
        boolean changed = dirty;
        dirty = false;
        return changed;
    }

    void startScan() {
        if (kind != Kind.HOST || scanning) return;
        scan = new PohDetectionService.StableScan();
        lastSampleTick = Integer.MIN_VALUE;
        message = null;
        scanning = dirty = true;
    }

    boolean sampleDue(int tick) {
        if (!scanning || tick == lastSampleTick) return false;
        lastSampleTick = tick;
        return true;
    }

    void sample(PohScanner.Detected observation) {
        if (!scanning) return;
        if (scan.ready(observation)) {
            furniture = observation;
            if (!furniture.nexus) {
                slots = Set.of();
                names = List.of();
                nexusRead = false;
            }
            message = TravelText.get("host.saved");
        }
        else if (!scan.timedOut()) return;
        else message = TravelText.get("scan.loading");
        scanning = false;
        dirty = true;
    }

    void menu(Set<Integer> current, List<String> visibleNames) {
        if (kind == Kind.HOST && (furniture == null || furniture.nexus) && (!nexusRead || !slots.equals(current) || !names.equals(visibleNames))) {
            nexusRead = true;
            names = List.copyOf(visibleNames);
            slots = Set.copyOf(current);
            dirty = true;
        }
    }
}
