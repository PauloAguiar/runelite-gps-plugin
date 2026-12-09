package gps;

import java.util.Collections;
import java.util.Set;
import java.util.function.Predicate;
import net.runelite.api.gameval.ObjectID;

/** The teleport-capable furniture, including variants with a different left-click action. */
public enum PohMount {
    GLORY("pohMountGlory", "Mounted amulet of glory", ShortestPathConfig::pohMountGlory,
        ObjectID.POH_TROPHY_AMULETOFGLORY_4),
    XERICS("pohMountXerics", "Mounted Xeric's talisman", ShortestPathConfig::pohMountXerics,
        ObjectID.POH_AMULET_XERIC, ObjectID.POH_AMULET_XERIC_LOOKOUT, ObjectID.POH_AMULET_XERIC_GLADE,
        ObjectID.POH_AMULET_XERIC_INFERNO, ObjectID.POH_AMULET_XERIC_HEART, ObjectID.POH_AMULET_XERIC_HONOUR),
    DIGSITE("pohMountDigsite", "Mounted digsite pendant", ShortestPathConfig::pohMountDigsite,
        ObjectID.POH_AMULET_DIGSITE, ObjectID.POH_AMULET_DIG_DIGSITE, ObjectID.POH_AMULET_DIG_FOSSIL, ObjectID.POH_AMULET_DIG_LITHKREN),
    MYTHICAL("pohMountMythical", "Mounted mythical cape", ShortestPathConfig::pohMountMythical,
        ObjectID.POH_TROPHY_MYTHICAL_CAPE, ObjectID.POH_MOUNTED_MYTHICALCAPE);

    final String key;
    final String label;
    final Predicate<ShortestPathConfig> manual;
    private final Set<Integer> ids;

    PohMount(String key, String label, Predicate<ShortestPathConfig> manual, Integer... ids) {
        this.key = key;
        this.label = label;
        this.manual = manual;
        this.ids = Set.of(ids);
    }

    boolean seenIn(Set<Integer> scene) { return !Collections.disjoint(ids, scene); }

    static boolean recognises(int id) {
        for (PohMount mount : values()) if (mount.ids.contains(id)) return true;
        return false;
    }
}
