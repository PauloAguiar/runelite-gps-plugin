package gps;

import java.util.*;
import java.util.function.Predicate;
import static net.runelite.api.gameval.ObjectID.*;

/** The teleport-capable furniture, including variants with a different left-click action. */
public enum PohMount {
    GLORY("pohMountGlory", "Mounted amulet of glory", "Amulet of Glory", "Mounted Glory", ShortestPathConfig::pohMountGlory,
        POH_TROPHY_AMULETOFGLORY_4),
    XERICS("pohMountXerics", "Mounted Xeric's talisman", "Xeric's Talisman", "Xeric's Talisman", ShortestPathConfig::pohMountXerics,
        POH_AMULET_XERIC, POH_AMULET_XERIC_LOOKOUT, POH_AMULET_XERIC_GLADE,
        POH_AMULET_XERIC_INFERNO, POH_AMULET_XERIC_HEART, POH_AMULET_XERIC_HONOUR),
    DIGSITE("pohMountDigsite", "Mounted digsite pendant", "Digsite", "Digsite Pendant", ShortestPathConfig::pohMountDigsite,
        POH_AMULET_DIGSITE, POH_AMULET_DIG_DIGSITE, POH_AMULET_DIG_FOSSIL, POH_AMULET_DIG_LITHKREN),
    MYTHICAL("pohMountMythical", "Mounted mythical cape", "Mythical cape", "Mythical Cape", ShortestPathConfig::pohMountMythical,
        POH_TROPHY_MYTHICAL_CAPE, POH_MOUNTED_MYTHICALCAPE);

    private static final PohMount[] MOUNTS = values();
    final String key;
    private final String objectName;
    final String routeLabel;
    final String label;
    final Predicate<ShortestPathConfig> manual;
    private final Set<Integer> ids;

    PohMount(String key, String label, String objectName, String routeLabel, Predicate<ShortestPathConfig> manual, Integer... ids) {
        this.key = key;
        this.label = label;
        this.objectName = objectName;
        this.routeLabel = routeLabel;
        this.manual = manual;
        this.ids = Set.of(ids);
    }

    /** The mount named by a transport's object interaction, or null for a jewellery box. */
    public static PohMount fromObject(String info) {
        if (info != null) for (PohMount mount : MOUNTS) if (info.contains(mount.objectName)) return mount;
        return null;
    }

    static Set<PohMount> matching(Predicate<PohMount> present) {
        Set<PohMount> matches = EnumSet.noneOf(PohMount.class);
        for (PohMount mount : MOUNTS) if (present.test(mount)) matches.add(mount);
        return matches;
    }

    boolean matches(int id) { return ids.contains(id); }

    boolean seenIn(Set<Integer> scene) { return !Collections.disjoint(ids, scene); }

    static boolean recognises(int id) {
        for (PohMount mount : MOUNTS) if (mount.ids.contains(id)) return true;
        return false;
    }
}
