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
 * Tracks furniture in an identified personal house. An explicit rescan replaces furniture choices.
 * Incomplete observations may preview furniture while the character is waiting for a stable scan.
 */
@Slf4j @RequiredArgsConstructor final class PohDetectionService {
    /** RSProfile-scoped: the last scan's furniture (see PohScanner.encode); present = scanned. */
    static final String CONFIG_KEY_POH_FURNITURE = "pohFurniture";
    static final int MAX_RESCAN_TICKS = 12;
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
    @Getter private volatile boolean confirmed;
    @Getter private boolean confirmedHere;
    private volatile String rescanMessage;
    private volatile StableScan rescan;
    private volatile boolean automatic;
    private boolean attemptedThisVisit;

    /** A replacement snapshot needs consecutive matching observations. A missing room breaks the streak. */
    static final class StableScan {
        private int ticks, matches;
        private PohScanner.Detected last;

        boolean ready(PohScanner.Detected now) {
            ticks++;
            matches = now == null ? 0 : now.equals(last) ? matches + 1 : 1;
            last = now;
            return matches >= RESCAN_STABLE_TICKS;
        }

        boolean timedOut() { return ticks >= MAX_RESCAN_TICKS; }
    }
    private boolean refreshPending;

    /** Request a replacement scan; the next ticks must see a stable house scene. */
    boolean requestRescan() { return requestRescan(false); }

    private boolean requestRescan(boolean auto) {
        automatic = auto;
        Scene current = scene.get();
        if (!current.isHouse() || buildingMode.getAsBoolean()) {
            finishRescan("outside");
            return false;
        }
        if (current.guestNexus()) {
            finishRescan("guest");
            return false;
        }
        rescan = new StableScan();
        rescanMessage = null;
        attemptedThisVisit = true;
        spawned.clear();
        return true;
    }

    void observeOwnVisit() {
        if (!smartDetect.getAsBoolean() || buildingMode.getAsBoolean()) attemptedThisVisit = false;
        else if (!attemptedThisVisit && rescan == null) requestRescan(true);
    }

    boolean isRescanPending() { return rescan != null && (!automatic || !confirmed); }

    String rescanMessage() { return rescanMessage; }

    void settingsChanged() { refreshPending = true; }

    private void finishRescan(String status) {
        rescan = null;
        if (automatic && confirmed) return;
        rescanMessage = status == null ? null : TravelText.get("scan." + status);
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
    ImmutableListMultimap<String, String> furnitureGroups() { return furnitureGroups(detected); }

    ImmutableListMultimap<String, String> furnitureGroups(PohScanner.Detected found) {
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
        attemptedThisVisit = false;
        spawned.clear();
        chunksLogged = false;
        if (rescan != null) finishRescan("changed");
    }

    /** Logged out: the next character starts from its own snapshot. */
    void reset() {
        detected = null;
        confirmed = false;
        confirmedHere = false;
        attemptedThisVisit = false;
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
        if (confirmed && rescan == null) return;
        Scene current = scene.get();
        boolean sceneIsHouse = current.isHouse();
        boolean inside = sceneIsHouse || !spawned.isEmpty();
        if (!inside) {
            if (rescan != null) finishRescan("left");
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
        if (rescan != null) {
            if (automatic && !smartDetect.getAsBoolean()) {
                finishRescan(null);
                return;
            }
            if (!sceneIsHouse || buildingNow) {
                finishRescan("outside");
                return;
            }
            // A replacement scan uses the tile walk alone: spawn evidence from an earlier
            // scene must never keep removed furniture alive.
            if (current.guestNexus()) {
                finishRescan("guest");
                return;
            }
            PohScanner.Detected candidate = loadedFurniture(current, portalNames.get().keySet());
            if (rescan.ready(candidate)) {
                finishRescan("saved");
                scanResult(candidate, true);
                spawned.clear();
                foundThisVisit = true;
                attempts = 0;
            }
            else if (rescan.timedOut()) finishRescan("loading");
            return;
        }
        if (!smartDetect.getAsBoolean() || foundThisVisit || attempts >= MAX_ATTEMPTS) return;
        attempts++;
        log.debug("[poh] scan attempt {} (sceneIsHouse={}, spawned={})", attempts, sceneIsHouse, spawned);
        foundThisVisit = scan(current);
    }

    static PohScanner.Detected loadedFurniture(Scene scene, Set<Integer> portals) {
        if (!scene.roomsLoaded()) return null;
        Set<Integer> ids = scene.objectIds();
        if (!ids.contains(ObjectID.POH_EXIT_PORTAL) && !ids.contains(ObjectID.POH_EXIT_PORTAL_WILDERNESS)) return null;
        return PohScanner.detect(ids, portals);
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
        PohScanner.Detected previous = confirmed ? detected : null;
        PohScanner.Detected snapshot = replaceDeclarations || detected == null ? found : detected.including(found);
        boolean changed = !snapshot.equals(detected);
        detected = snapshot;
        if (replaceDeclarations) confirmedHere = true;
        if (!changed && (!replaceDeclarations || automatic && confirmed)) return;
        if (replaceDeclarations) {
            Map<String, Object> before = new HashMap<>();
            if (automatic && previous != null) previous.forEachSetting(before::put);
            found.forEachSetting((key, value) -> {
                if (automatic) {
                    Object prior = before.get(key);
                    if (value.equals(prior)) return;
                    Object configured = configManager.getRSProfileConfiguration(configGroup, key, value.getClass());
                    if (configured != null && !configured.equals(prior)) return;
                }
                declarations.set(key, value);
            });
            configManager.setRSProfileConfiguration(configGroup, CONFIG_KEY_POH_FURNITURE, PohScanner.encode(found) + CONFIRMED_SUFFIX);
            confirmed = true;
        }
        refreshPending = true;
    }
}
