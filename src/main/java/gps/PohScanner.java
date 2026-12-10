package gps;

import java.util.*;
import java.util.function.IntPredicate;
import gps.transport.Transport;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import static net.runelite.api.gameval.ObjectID.*;

/**
 * Maps the furniture object ids seen in a scanned player-owned house to the config declarations
 * they imply. Pure logic over object ids (the plugin supplies them from the live scene), so the
 * mapping is unit-testable.
 * <p>
 * Furniture with a stable object id is auto-detected: the jewellery box (its tier), fairy ring,
 * spirit tree and obelisk, which map 1:1 to a config declaration, and the portal chamber's
 * portals, read by the ids the portal rows name (one per destination and material), so only the
 * built ones are routed through. A portal nexus is recognised as present (the teleports it holds
 * are its rows' own slot varbits). Wall and floor mounts are tracked by their built object variants.
 */
public final class PohScanner {
    /** What a house scan found: the present 1:1 features, and the jewellery-box tier. */
    @EqualsAndHashCode @RequiredArgsConstructor(access = AccessLevel.PACKAGE) public static final class Detected {
        final boolean fairyRing;
        final boolean spiritTree;
        final boolean obelisk;
        final JewelleryBoxTier jewelleryBox;
        /** The portal chamber portals seen, by object id (see {@code PathfinderConfig.getPohPortalNames}). */
        final Set<Integer> portals;
        final boolean nexus;
        final Set<PohMount> mounts;

        boolean any() {
            return fairyRing || spiritTree || obelisk || jewelleryBox != JewelleryBoxTier.NONE || !portals.isEmpty() || nexus || !mounts.isEmpty();
        }

        void forEachSetting(PohDetectionService.Declarations declarations) {
            declarations.set("usePohFairyRing", fairyRing);
            declarations.set("usePohSpiritTree", spiritTree);
            declarations.set("usePohObelisk", obelisk);
            declarations.set("pohJewelleryBoxTier", jewelleryBox);
            for (PohMount mount : PohMount.values()) declarations.set(mount.key, mounts.contains(mount));
        }

        /** A passive visit supplies positive evidence only. A requested rescan replaces the whole snapshot. */
        Detected including(Detected observed) {
            Set<Integer> seenPortals = new HashSet<>(portals);
            seenPortals.addAll(observed.portals);
            JewelleryBoxTier tier = jewelleryBox.ordinal() >= observed.jewelleryBox.ordinal() ? jewelleryBox : observed.jewelleryBox;
            Set<PohMount> seenMounts = EnumSet.noneOf(PohMount.class);
            seenMounts.addAll(mounts);
            seenMounts.addAll(observed.mounts);
            return new Detected(fairyRing || observed.fairyRing, spiritTree || observed.spiritTree,
                obelisk || observed.obelisk, tier, seenPortals, nexus || observed.nexus, seenMounts);
        }
    }

    /**
     * Serializes a scan result for cross-session storage: the jewellery-box tier followed by the
     * present feature flags and the portals' object ids, comma-separated (e.g.
     * {@code "ORNATE,fairyRing,obelisk,nexus,portal:60790"}).
     */
    public static String encode(Detected detected) {
        if (detected == null) return null;
        var sb = new StringBuilder(detected.jewelleryBox.name());
        if (detected.fairyRing) sb.append(",fairyRing");
        if (detected.spiritTree) sb.append(",spiritTree");
        if (detected.obelisk) sb.append(",obelisk");
        if (detected.nexus) sb.append(",nexus");
        for (int id : new TreeSet<>(detected.portals)) sb.append(",portal:").append(id);
        for (PohMount mount : detected.mounts) sb.append(",mount:").append(mount.name());
        return sb.toString();
    }

    /** Parses {@link #encode}'s format. Null on missing or malformed data (treated as "never scanned"). */
    public static Detected decode(String encoded) {
        if (encoded == null || encoded.isEmpty()) return null;
        String[] parts = encoded.split(",");
        JewelleryBoxTier tier;
        try {
            tier = JewelleryBoxTier.valueOf(parts[0]);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
        Set<String> flags = new HashSet<>(Arrays.asList(parts));
        Set<Integer> portals = new HashSet<>();
        for (var flag : flags)
            if (flag.startsWith("portal:"))
                try {
                    portals.add(Integer.parseInt(flag.substring(7)));
                }
                catch (NumberFormatException e) {
                    return null;
                }
        Set<PohMount> mounts = EnumSet.noneOf(PohMount.class);
        for (PohMount mount : PohMount.values()) if (flags.contains("mount:" + mount.name())) mounts.add(mount);
        return new Detected(flags.contains("fairyRing"), flags.contains("spiritTree"),
            flags.contains("obelisk"), tier, portals, flags.contains("nexus"), mounts);
    }

    private static final Set<Integer> SPIRIT_TREES = Set.of(
        POH_SPIRIT_TREE, XMAS20_POH_SPIRIT_TREE, LEAGUE_5_POH_SPIRIT_TREE);
    private static final Set<Integer> COMBINED_TREES = Set.of(
        POH_SPIRIT_RING, XMAS20_POH_SPIRIT_RING, LEAGUE_5_POH_SPIRIT_RING);
    private static final Set<Integer> NEXUS_IDS = Set.of(
        POH_NEXUS_PORTAL_1, POH_NEXUS_PORTAL_2, POH_NEXUS_PORTAL_3, POH_NEXUS_PORTAL_LEAGUE_5);
    private static final Set<Integer> OTHER_FURNITURE = Set.of(
        POH_FAIRY_RING, POH_WILDERNESS_OBELISK,
        POH_JEWELLERY_BOX_1, POH_JEWELLERY_BOX_2, POH_JEWELLERY_BOX_3);

    /** The physical variants that perform a virtual house departure in the player's actual layout. */
    static IntPredicate exitObjects(Transport exit, int target, Map<Integer, String> portals) {
        if (target == POH_EXIT_PORTAL) return id -> id == target || id == POH_EXIT_PORTAL_WILDERNESS;
        switch (exit.getType()) {
            case TELEPORTATION_PORTAL_POH:
                if (exit.getObjectInfo().contains("Portal Nexus")) return NEXUS_IDS::contains;
                return id -> {
                    String name = portals.get(id);
                    return name != null && (exit.getOrigin() == HostedHouse.LANDING ? HostedHouse.PREFIX + name : name).equals(exit.getDisplayInfo());
                };
            case SPIRIT_TREE:
                return id -> SPIRIT_TREES.contains(id) || COMBINED_TREES.contains(id);
            case FAIRY_RING:
                return id -> id == POH_FAIRY_RING || COMBINED_TREES.contains(id);
            case TELEPORTATION_BOX:
                PohMount mount = PohMount.fromObject(exit.getObjectInfo());
                if (mount != null) return mount::matches;
                JewelleryBoxTier required = JewelleryBoxTier.required(exit.getObjectInfo());
                Set<Integer> boxes = new HashSet<>();
                for (var tier : JewelleryBoxTier.values()) if (tier.supports(required)) boxes.add(tier.getSceneId());
                return boxes::contains;
            default:
                return id -> id == target;
        }
    }

    /**
     * Whether this object id is POH furniture the scanner recognises, {@code portalIds} being the
     * portal rows' objects. These ids only exist inside player-owned houses, so one spawning is
     * also proof the loaded scene is a house.
     */
    public static boolean isRecognised(int objectId, Set<Integer> portalIds) {
        return OTHER_FURNITURE.contains(objectId) || SPIRIT_TREES.contains(objectId) || COMBINED_TREES.contains(objectId)
            || NEXUS_IDS.contains(objectId) || portalIds.contains(objectId) || PohMount.recognises(objectId);
    }

    public static Detected detect(Set<Integer> objectIds, Set<Integer> portalIds) {
        Set<Integer> portals = new HashSet<>(objectIds);
        portals.retainAll(portalIds);
        boolean nexus = !Collections.disjoint(objectIds, NEXUS_IDS);
        boolean combinedTree = !Collections.disjoint(objectIds, COMBINED_TREES);
        boolean fairyRing = combinedTree || objectIds.contains(POH_FAIRY_RING);
        boolean spiritTree = combinedTree || !Collections.disjoint(objectIds, SPIRIT_TREES);
        boolean obelisk = objectIds.contains(POH_WILDERNESS_OBELISK);
        // Tiers are cumulative (each includes the ones below); pick the highest built.
        JewelleryBoxTier box = JewelleryBoxTier.NONE;
        for (var tier : JewelleryBoxTier.values()) if (objectIds.contains(tier.getSceneId())) box = tier;
        Set<PohMount> mounts = EnumSet.noneOf(PohMount.class);
        for (PohMount mount : PohMount.values()) if (mount.seenIn(objectIds)) mounts.add(mount);
        return new Detected(fairyRing, spiritTree, obelisk, box, portals, nexus, mounts);
    }
}
