package gps;

import java.util.*;
import java.util.*;
import java.util.function.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.config.*;

/**
 * Passive visits add recognised furniture to the character's snapshot. An explicit rescan can
 * replace it and lower the four detectable declarations. Being inside a house is judged by two
 * independent signals (single-signal attempts failed in the field): the instance's template
 * regions are house regions, or recognised house furniture spawned in this scene. The scan
 * repeats each tick until something is found (the scene can still be populating on the entry
 * tick), capped so a bare house does not rescan forever; leaving the house or leaving building
 * mode re-arms it. The result persists per character so the next session starts scanned.
 */
@Slf4j @RequiredArgsConstructor final class PohDetectionService {
    /** RSProfile-scoped: the last scan's furniture (see PohScanner.encode); present = scanned. */
    static final String CONFIG_KEY_POH_FURNITURE = "pohFurniture";
    /** Bounds the "scene still loading" retries. */
    static final int MAX_ATTEMPTS = 6;
    /** Matching observations of the loaded scene required before an explicit rescan can remove furniture. */
    static final int RESCAN_STABLE_TICKS = 3;
    // The character's saved nexus slots and left-click choice. The *_TEMP variables belong
    // to the open menu and may describe a host's house.
    private static final Set<Integer> NEXUS_VARPS = Set.of(VarPlayerID.POH_NEXUS_TELEPORT,
        VarPlayerID.POH_NEXUS_TELEPORT1, VarPlayerID.POH_NEXUS_TELEPORT2, VarPlayerID.POH_NEXUS_TELEPORT3,
        VarPlayerID.POH_NEXUS_TELEPORT4, VarPlayerID.POH_NEXUS_TELEPORT5, VarPlayerID.POH_NEXUS_TELEPORT6,
        VarPlayerID.POH_NEXUS_TELEPORT7, VarPlayerID.POH_NEXUS_TELEPORT8, VarPlayerID.POH_NEXUS_TELEPORT9);

    /** What the scan reads from the loaded scene. */
    interface Scene {
        boolean isHouse();

        boolean isInstance();

        String describeChunks();

        Set<Integer> objectIds();
    }

    /** Passive scans can raise these four settings. A requested rescan can replace them. */
    interface Declarations {
        boolean fairyRing();

        boolean spiritTree();

        boolean obelisk();

        JewelleryBoxTier jewelleryBoxTier();

        void raise(String key, Object value);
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

    private volatile boolean scanned;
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
    private volatile boolean rescanPending;
    private PohScanner.Detected rescanCandidate;
    private int rescanMatches;
    private boolean refreshPending;

    /** Request a replacement scan; the next ticks must see a stable house scene. */
    boolean requestRescan() {
        if (!scene.get().isHouse() || buildingMode.getAsBoolean()) return false;
        rescanPending = true;
        rescanCandidate = null;
        rescanMatches = 0;
        spawned.clear();
        return true;
    }

    boolean isRescanPending() { return rescanPending; }

    void widgetLoaded(int groupId) {
        if (groupId == InterfaceID.TELENEXUS_TELEPORT || groupId == InterfaceID.TELENEXUS) refreshPending = true;
    }

    void varpChanged(int varpId) {
        if (varpId >= 0 && NEXUS_VARPS.contains(varpId)) refreshPending = true;
    }

    /** Whether the house has been scanned (this session or restored from the last). */
    boolean isScanned() { return scanned; }

    PohScanner.Detected detected() { return detected; }

    /** The furniture the last scan recognised, as display names (empty until scanned). */
    List<String> detectedNames() {
        PohScanner.Detected found = detected;
        if (found == null) return List.of();
        List<String> names = new ArrayList<>();
        if (found.jewelleryBox != JewelleryBoxTier.NONE) names.add(found.jewelleryBox + " jewellery box");
        if (found.fairyRing) names.add("Fairy ring");
        if (found.spiritTree) names.add("Spirit tree");
        if (found.obelisk) names.add("Obelisk");
        List<String> portals = new ArrayList<>();
        for (int id : found.portals) portals.add(portalNames.get().getOrDefault(id, "Portal " + id));
        Collections.sort(portals);
        names.addAll(portals);
        if (found.nexus) names.add("Portal nexus");
        return names;
    }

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
        spawned.clear();
        chunksLogged = false;
        rescanCandidate = null;
        rescanMatches = 0;
    }

    /** Logged out: the next character starts from its own snapshot. */
    void reset() {
        scanned = false;
        detected = null;
        foundThisVisit = false;
        attempts = 0;
        spawned.clear();
        lastChunksLogged = null;
        rescanPending = false;
        rescanCandidate = null;
        rescanMatches = 0;
        refreshPending = false;
        building = false;
    }

    /** A game object spawned: recognised house furniture is unambiguous in-house evidence. */
    void furnitureSpawned(int objectId) {
        if (PohScanner.isRecognised(objectId, portalNames.get().keySet()) && spawned.add(objectId)) {
            foundThisVisit = false;
            attempts = 0;
            log.debug("[poh] recognised furniture spawned: {}", objectId);
        }
    }

    /** Restores the persisted scan when none has run this session. */
    void restore() {
        if (scanned) return;
        PohScanner.Detected stored = PohScanner.decode(configManager.getRSProfileConfiguration(configGroup, CONFIG_KEY_POH_FURNITURE));
        if (stored != null) {
            detected = stored;
            scanned = true;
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
        Scene current = scene.get();
        boolean sceneIsHouse = current.isHouse();
        boolean inside = sceneIsHouse || !spawned.isEmpty();
        if (!inside) {
            rescanPending = false;
            rescanCandidate = null;
            rescanMatches = 0;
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
            foundThisVisit = false;
            attempts = 0;
            return;
        }
        // Leaving building mode re-arms the scan: furniture built this visit gets detected without
        // exiting the house.
        boolean buildingNow = buildingMode.getAsBoolean();
        if (building && !buildingNow) {
            foundThisVisit = false;
            attempts = 0;
        }
        building = buildingNow;
        if (rescanPending) {
            if (!sceneIsHouse || buildingNow) {
                rescanCandidate = null;
                rescanMatches = 0;
                return;
            }
            // A replacement scan uses the tile walk alone: spawn evidence from an earlier
            // scene must never keep removed furniture alive.
            PohScanner.Detected candidate = PohScanner.detect(current.objectIds(), portalNames.get().keySet());
            rescanMatches = candidate.sameAs(rescanCandidate) ? rescanMatches + 1 : 1;
            rescanCandidate = candidate;
            if (rescanMatches >= RESCAN_STABLE_TICKS) {
                rescanPending = false;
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
        boolean changed = !snapshot.sameAs(detected);
        scanned = true;
        detected = snapshot;
        if (!changed && !replaceDeclarations) {
            return; // nothing new this scan: do not churn the config or the panel
        }
        // Persist per character, so next session's panel starts in the "scanned" state.
        if (changed) configManager.setRSProfileConfiguration(configGroup, CONFIG_KEY_POH_FURNITURE, PohScanner.encode(snapshot));
        if (replaceDeclarations) {
            if (declarations.fairyRing() != found.fairyRing) declarations.raise("usePohFairyRing", found.fairyRing);
            if (declarations.spiritTree() != found.spiritTree) declarations.raise("usePohSpiritTree", found.spiritTree);
            if (declarations.obelisk() != found.obelisk) declarations.raise("usePohObelisk", found.obelisk);
            if (declarations.jewelleryBoxTier() != found.jewelleryBox)
                declarations.raise("pohJewelleryBoxTier", found.jewelleryBox);
        }
        else {
            // Routine scans may only raise declarations: a partial load cannot clear furniture.
            if (found.fairyRing && !declarations.fairyRing()) declarations.raise("usePohFairyRing", true);
            if (found.spiritTree && !declarations.spiritTree()) declarations.raise("usePohSpiritTree", true);
            if (found.obelisk && !declarations.obelisk()) declarations.raise("usePohObelisk", true);
            if (found.jewelleryBox.ordinal() > declarations.jewelleryBoxTier().ordinal())
                declarations.raise("pohJewelleryBoxTier", found.jewelleryBox);
        }
        refreshPending = true;
    }
}
