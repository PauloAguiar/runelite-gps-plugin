package gps;

import java.util.Collections;
import java.util.Set;
import java.util.function.Predicate;
import net.runelite.api.gameval.ObjectID;

/** The teleport-capable furniture, including variants with a different left-click action. */
public enum PohMount {
    GLORY("pohMountGlory", "Mounted amulet of glory", "Amulet of Glory", "Mounted Glory", ShortestPathConfig::pohMountGlory,
        ObjectID.POH_TROPHY_AMULETOFGLORY_4),
    XERICS("pohMountXerics", "Mounted Xeric's talisman", "Xeric's Talisman", "Xeric's Talisman", ShortestPathConfig::pohMountXerics,
        ObjectID.POH_AMULET_XERIC, ObjectID.POH_AMULET_XERIC_LOOKOUT, ObjectID.POH_AMULET_XERIC_GLADE,
        ObjectID.POH_AMULET_XERIC_INFERNO, ObjectID.POH_AMULET_XERIC_HEART, ObjectID.POH_AMULET_XERIC_HONOUR),
    DIGSITE("pohMountDigsite", "Mounted digsite pendant", "Digsite", "Digsite Pendant", ShortestPathConfig::pohMountDigsite,
        ObjectID.POH_AMULET_DIGSITE, ObjectID.POH_AMULET_DIG_DIGSITE, ObjectID.POH_AMULET_DIG_FOSSIL, ObjectID.POH_AMULET_DIG_LITHKREN),
    MYTHICAL("pohMountMythical", "Mounted mythical cape", "Mythical cape", "Mythical Cape", ShortestPathConfig::pohMountMythical,
        ObjectID.POH_TROPHY_MYTHICAL_CAPE, ObjectID.POH_MOUNTED_MYTHICALCAPE);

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

    boolean matches(int id) { return ids.contains(id); }

    boolean seenIn(Set<Integer> scene) { return !Collections.disjoint(ids, scene); }

    static boolean recognises(int id) {
        for (PohMount mount : MOUNTS) if (mount.ids.contains(id)) return true;
        return false;
    }
}
