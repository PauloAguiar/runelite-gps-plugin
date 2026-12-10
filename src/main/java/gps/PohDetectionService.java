package gps;

import com.google.common.collect.ImmutableListMultimap;
import java.util.*;
import java.util.function.*;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ObjectID;
import static net.runelite.api.gameval.VarPlayerID.*;
import net.runelite.client.config.*;

/**
 * Passive visits preview furniture until the character confirms their own house. An explicit rescan
 * replaces the snapshot and reconciles the character's furniture settings. Being inside a house is judged by two
 * independent signals (single-signal attempts failed in the field): the instance's template
 * regions are house regions, or recognised house furniture spawned in this scene. The scan
 * repeats each tick until something is found (the scene can still be populating on the entry
 * tick), capped so a bare house does not rescan forever; leaving the house or leaving building
 * mode re-arms it. The result persists per character so the next session starts scanned.
 */
@Slf4j @RequiredArgsConstructor final class PohDetectionService {
    /** RSProfile-scoped: the last scan's furniture (see PohScanner.encode); present = scanned. */
    static final String CONFIG_KEY_POH_FURNITURE = "pohFurniture";
    private static final int MAX_RESCAN_TICKS = 12;
    private static final String CONFIRMED_SUFFIX = ",confirmed";
    /** Bounds the "scene still loading" retries. */
    static final int MAX_ATTEMPTS = 6;
    /** Matching observations of the loaded scene required before an explicit rescan can remove furniture. */
    static final int RESCAN_STABLE_TICKS = 3;
    // The character's saved nexus slots and left-click choice. The *_TEMP variables belong
    // to the open menu and may describe a host's house.
    private static final Set<Integer> NEXUS_VARPS = Set.of(POH_NEXUS_TELEPORT,
        POH_NEXUS_TELEPORT1, POH_NEXUS_TELEPORT2, POH_NEXUS_TELEPORT3,
        POH_NEXUS_TELEPORT4, POH_NEXUS_TELEPORT5, POH_NEXUS_TELEPORT6,
        POH_NEXUS_TELEPORT7, POH_NEXUS_TELEPORT8, POH_NEXUS_TELEPORT9);

    /** What the scan reads from the loaded scene. */
    interface Scene {
        boolean isHouse();

        boolean roomsLoaded();

        boolean guestNexus();

        boolean isInstance();

        String describeChunks();

        Set<Integer> objectIds();
    }

    /** Only the explicitly confirmed house can change the character's furniture choices. */
    interface Declarations {
        void set(String key, Object value);
    }

    private final Supplier<Scene> scene;
    private final BooleanSupplier buildingMode;
    private final BooleanSupplier smartDetect;
    private final Declarations declarations;
    private final ConfigManager configManager;
    private final String configGroup;
    private final Runnable onChanged;
    /** The portal rows' objects by id, the names for the panel (PathfinderConfig.getPohPortalNames). */
    private final Supplier<Map<Integer, String>> portalNames;

    private volatile PohScanner.Detected detected;
    // Reset when the player leaves the house, so the next visit re-scans (catching new furniture).
    private boolean foundThisVisit;
    private int attempts;
    // Recognised furniture ids seen spawning in the current scene: proof of being in a house.
    private final Set<Integer> spawned = new HashSet<>();
    // One decoded chunk dump per scene when an instance is judged NOT a house.
    private boolean chunksLogged;
    // The last not-a-house chunk summary logged: a scene rebuild inside the same instance repeats it.
    private String lastChunksLogged;
    // Tracks building mode so leaving it re-arms the scan.
    private boolean building;
    @Getter private volatile boolean rescanPending;
    @Getter private volatile boolean confirmed;
    @Getter private boolean confirmedHere;
    private volatile String rescanMessage;
    private int rescanTicks;
    private PohScanner.Detected rescanCandidate;
    private int rescanMatches;
    private boolean refreshPending;

    /** Request a replacement scan; the next ticks must see a stable house scene. */
    boolean requestRescan() {
        Scene current = scene.get();
        if (current.guestNexus()) {
            finishRescan("This nexus differs from your personal slots. Rescan in your own house.");
            return false;
        }
        if (!current.isHouse() || buildingMode.getAsBoolean()) {
            finishRescan("Enter your own house with building mode off, then rescan.");
            return false;
        }
        rescanTicks = 0;
        rescanMessage = null;
        rescanPending = true;
        rescanCandidate = null;
        rescanMatches = 0;
        spawned.clear();
        return true;
    }

    String rescanMessage() { return rescanMessage; }

    void settingsChanged() { refreshPending = true; }

    private void finishRescan(String message) {
        rescanPending = false;
        rescanCandidate = null;
        rescanMatches = 0;
        rescanMessage = message;
        refreshPending = true;
    }

    void widgetLoaded(int groupId) {
        if (groupId == InterfaceID.TELENEXUS_TELEPORT || groupId == InterfaceID.TELENEXUS) refreshPending = true;
    }

    void varpChanged(int varpId) {
        if (NEXUS_VARPS.contains(varpId)) refreshPending = true;
    }

    /** Whether the house has been scanned (this session or restored from the last). */
    boolean isScanned() { return detected != null; }

    PohScanner.Detected detected() { return detected; }

    /** Exact detected names grouped by their furniture sprite, in the same order as the scan list. */
    ImmutableListMultimap<String, String> furnitureGroups() {
        PohScanner.Detected found = detected;
        if (found == null) return ImmutableListMultimap.of();
        var groups = ImmutableListMultimap.<String, String>builder();
        if (found.jewelleryBox != JewelleryBoxTier.NONE) groups.put("jewellery_box", found.jewelleryBox + " jewellery box");
        if (found.fairyRing) groups.put("fairy_ring", "Fairy ring");
        if (found.spiritTree) groups.put("spirit_tree", "Spirit tree");
        if (found.obelisk) groups.put("obelisk", "Obelisk");
        for (PohMount mount : found.mounts) groups.put("mounted_glory", mount.label);
        found.portals.stream().map(id -> portalNames.get().getOrDefault(id, "Portal " + id)).sorted()
            .forEach(name -> groups.put("portal_chamber", name));
        if (found.nexus) groups.put("portal_chamber", "Portal nexus");
        return groups.build();
    }

    List<String> detectedNames() { return furnitureGroups().values().asList(); }

    /** The portal chamber portals the last scan saw, by object id (empty until scanned). */
    Set<Integer> builtPortals() {
        PohScanner.Detected found = detected;
        return found == null ? Set.of() : found.portals;
    }

    /** Whether the last scan saw a portal nexus. */
    boolean hasNexus() {
        PohScanner.Detected found = detected;
        return found != null && found.nexus;
    }

    /** A scene rebuild: the spawn evidence belonged to the old scene; the chunk-dump log re-arms. */
    void onSceneLoading() {
        confirmedHere = false;
        spawned.clear();
        chunksLogged = false;
        if (rescanPending) finishRescan("The scene changed. When your house finishes loading, rescan again.");
    }

    /** Logged out: the next character starts from its own snapshot. */
    void reset() {
        detected = null;
        confirmed = false;
        confirmedHere = false;
        spawned.clear();
        chunksLogged = false;
        finishRescan(null);
        rearmVisit();
        lastChunksLogged = null;
        refreshPending = false;
        building = false;
    }

    /** A game object spawned: recognised house furniture is unambiguous in-house evidence. */
    void furnitureSpawned(int objectId) {
        if (!confirmed && PohScanner.isRecognised(objectId, portalNames.get().keySet()) && spawned.add(objectId)) {
            rearmVisit();
            log.debug("[poh] recognised furniture spawned: {}", objectId);
        }
    }

    private void rearmVisit() {
        foundThisVisit = false;
        attempts = 0;
    }

    /** Restores the persisted scan when none has run this session. */
    void restore() {
        if (isScanned()) return;
        String encoded = configManager.getRSProfileConfiguration(configGroup, CONFIG_KEY_POH_FURNITURE);
        PohScanner.Detected stored = PohScanner.decode(encoded);
        if (stored != null) {
            detected = stored;
            confirmed = encoded.endsWith(CONFIRMED_SUFFIX);
        }
    }

    /** Client thread, once per game tick. */
    void onTick() {
        scanHouse();
        if (refreshPending) {
            refreshPending = false;
            if (onChanged != null) onChanged.run();
        }
    }

    private void scanHouse() {
        if (confirmed && !rescanPending) return;
        Scene current = scene.get();
        boolean sceneIsHouse = current.isHouse();
        boolean inside = sceneIsHouse || !spawned.isEmpty();
        if (!inside) {
            if (rescanPending) finishRescan("You left the house before the rescan finished.");
            // Diagnosability: when an instance is judged not-a-house, log its template chunks once
            // per scene, so a missed house shows in the client log; a large instanced area rebuilds
            // the scene every few dozen tiles, so the same summary is not repeated.
            if (!chunksLogged && log.isDebugEnabled() && current.isInstance()) {
                chunksLogged = true;
                String chunks = current.describeChunks();
                if (!chunks.equals(lastChunksLogged)) {
                    lastChunksLogged = chunks;
                    log.debug("[poh] instance not judged a house; template chunks: {}", chunks);
                }
            }
            rearmVisit();
            return;
        }
        // Leaving building mode re-arms the scan: furniture built this visit gets detected without
        // exiting the house.
        boolean buildingNow = buildingMode.getAsBoolean();
        if (building && !buildingNow) {
            rearmVisit();
        }
        building = buildingNow;
        if (rescanPending) {
            if (!sceneIsHouse || buildingNow) {
                finishRescan("Enter your own house with building mode off, then rescan.");
                return;
            }
            // A replacement scan uses the tile walk alone: spawn evidence from an earlier
            // scene must never keep removed furniture alive.
            if (current.guestNexus()) {
                finishRescan("This nexus differs from your personal slots. Rescan in your own house.");
                return;
            }
            if (++rescanTicks > MAX_RESCAN_TICKS) {
                finishRescan("The house did not finish loading. Move near your exit portal and rescan.");
                return;
            }
            Set<Integer> ids = current.roomsLoaded() ? current.objectIds() : Set.of();
            if (!ids.contains(ObjectID.POH_EXIT_PORTAL) && !ids.contains(ObjectID.POH_EXIT_PORTAL_WILDERNESS)) {
                rescanMatches = 0;
                rescanCandidate = null;
                return;
            }
            PohScanner.Detected candidate = PohScanner.detect(ids, portalNames.get().keySet());
            rescanMatches = candidate.equals(rescanCandidate) ? rescanMatches + 1 : 1;
            rescanCandidate = candidate;
            if (rescanMatches >= RESCAN_STABLE_TICKS) {
                finishRescan("House rescan saved for this character.");
                scanResult(candidate, true);
                spawned.clear();
                foundThisVisit = true;
                attempts = 0;
            }
            return;
        }
        if (!smartDetect.getAsBoolean() || foundThisVisit || attempts >= MAX_ATTEMPTS) return;
        attempts++;
        log.debug("[poh] scan attempt {} (sceneIsHouse={}, spawned={})", attempts, sceneIsHouse, spawned);
        foundThisVisit = scan(current);
    }

    private boolean scan(Scene current) {
        Set<Integer> ids = new HashSet<>(current.objectIds());
        // Spawn-event evidence joins the tile scan: authoritative even if the tile walk missed it.
        ids.addAll(spawned);
        PohScanner.Detected found = PohScanner.detect(ids, portalNames.get().keySet());
        log.debug("[poh] scanned {} object ids, detected: {}", ids.size(), PohScanner.encode(found));
        scanResult(found, false);
        return found.any();
    }

    private void scanResult(PohScanner.Detected found, boolean replaceDeclarations) {
        PohScanner.Detected snapshot = replaceDeclarations || detected == null ? found : detected.including(found);
        boolean changed = !snapshot.equals(detected);
        detected = snapshot;
        if (!changed && !replaceDeclarations) {
            return; // nothing new this scan: do not churn the config or the panel
        }
        if (replaceDeclarations) {
            // Pin every setting for this character, even when it matches a legacy manual choice.
            found.forEachSetting(declarations);
            configManager.setRSProfileConfiguration(configGroup, CONFIG_KEY_POH_FURNITURE, PohScanner.encode(found) + CONFIRMED_SUFFIX);
            confirmed = true;
            confirmedHere = true;
        }
        refreshPending = true;
    }
}
