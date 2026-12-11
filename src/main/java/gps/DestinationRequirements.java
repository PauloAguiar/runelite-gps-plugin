package gps;

import java.util.*;
import lombok.Getter;
import net.runelite.api.*;
import gps.transport.parser.*;

/**
 * Optional access requirements for a destination tile (e.g. bank booths). Empty requirements mean
 * the destination is always usable when reached.
 */
public final class DestinationRequirements {
    /**
     * All-zero skill array; no skill requirements.
     */
    public static final DestinationRequirements EMPTY = new DestinationRequirements(null, null, null, null);

    @Getter private final int[] skillLevels;
    @Getter private final Set<Quest> quests;
    @Getter private final Set<VarRequirement> varbits;
    @Getter private final Set<VarRequirement> varPlayers;

    public DestinationRequirements(int[] skillLevels, Set<Quest> quests, Set<VarRequirement> varbits, Set<VarRequirement> varPlayers) {
        this.skillLevels = skillLevels != null ? skillLevels : new int[Skill.values().length + 3];
        this.quests = quests != null ? quests : Collections.emptySet();
        this.varbits = varbits != null ? varbits : Collections.emptySet();
        this.varPlayers = varPlayers != null ? varPlayers : Collections.emptySet();
    }

    /**
     * @return a merged requirement when the same tile appears on multiple rows (max skills, union sets).
     */
    public static DestinationRequirements merge(DestinationRequirements a, DestinationRequirements b) {
        if (a == null || a.isEmpty()) return b != null ? b : EMPTY;
        if (b == null || b.isEmpty()) return a;
        var skills = new int[Skill.values().length + 3];
        for (int i = 0; i < skills.length; i++) skills[i] = Math.max(a.skillLevels[i], b.skillLevels[i]);
        return new DestinationRequirements(skills, union(a.quests, b.quests), union(a.varbits, b.varbits), union(a.varPlayers, b.varPlayers));
    }

    private static <T> Set<T> union(Set<T> first, Set<T> second) {
        var merged = new HashSet<>(first);
        merged.addAll(second);
        return merged;
    }

    public boolean isEmpty() {
        if (!quests.isEmpty()) return false;
        if (!varbits.isEmpty() || !varPlayers.isEmpty()) return false;
        for (int level : skillLevels) {
            if (level > 0) return false;
        }
        return true;
    }
}
