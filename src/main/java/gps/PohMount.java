package gps;

import java.util.*;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;

/** The teleport-capable furniture, including variants with a different left-click action. */
@RequiredArgsConstructor public enum PohMount {
    GLORY("pohMountGlory", "Mounted amulet of glory", "Amulet of Glory", "Mounted Glory", ShortestPathConfig::pohMountGlory),
    XERICS("pohMountXerics", "Mounted Xeric's talisman", "Xeric's Talisman", "Xeric's Talisman", ShortestPathConfig::pohMountXerics),
    DIGSITE("pohMountDigsite", "Mounted digsite pendant", "Digsite", "Digsite Pendant", ShortestPathConfig::pohMountDigsite),
    MYTHICAL("pohMountMythical", "Mounted mythical cape", "Mythical cape", "Mythical Cape", ShortestPathConfig::pohMountMythical);

    private static final PohMount[] MOUNTS = values();
    final String key;
    final String label;
    private final String objectName;
    final String routeLabel;
    final Predicate<ShortestPathConfig> manual;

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

    boolean matches(int id) { return PohScanner.variants(name()).contains(id); }

    boolean seenIn(Set<Integer> scene) { return !Collections.disjoint(PohScanner.variants(name()), scene); }
}
