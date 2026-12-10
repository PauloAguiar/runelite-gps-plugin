package gps;

import gps.pathfinder.PathfinderConfig;
import java.util.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.util.Text;

/** Tracks the five farmable spirit trees from the travel menu, with a snapshot per character. */
@RequiredArgsConstructor final class SpiritTreeSync {
    static final String CONFIG_KEY_SPIRIT_TREES = "plantedSpiritTrees";
    private static final int MENU = 217, MENU_NEW = 9142;
    private static final String TITLE = "Spirit Tree Locations";
    private static final String DISABLED_COLOUR = "<col=5f5f5f>";
    // Older builds could save an empty string after reading an unrelated menu.
    private static final String CONFIRMED_NONE = "none";

    private final ConfigManager configManager;
    private final String configGroup;
    private final PathfinderConfig pathfinderConfig;
    private final Runnable onSynced;
    @Getter(AccessLevel.PACKAGE) private boolean parsedLive;

    boolean isSynced() { return pathfinderConfig.availableSpiritTrees != null; }

    /** The planted patches in menu order. */
    List<String> planted() {
        Set<String> available = pathfinderConfig.availableSpiritTrees;
        if (available == null) return List.of();
        List<String> planted = new ArrayList<>(PathfinderConfig.FARMABLE_SPIRIT_TREES);
        planted.retainAll(available);
        return planted;
    }

    /**
     * Both the classic and modern menu scripts receive the title followed by the pipe-separated
     * options. Read the server's list before the UI adds hotkeys, colours the numbering or hides rows.
     */
    void scriptPreFired(ScriptPreFired event) {
        if ((event.getScriptId() != MENU && event.getScriptId() != MENU_NEW) || event.getScriptEvent() == null) return;
        Object[] args = event.getScriptEvent().getArguments();
        if (args == null || args.length < 3 || !TITLE.equals(args[1])) return;
        for (int i = 2; i < args.length; i++) {
            if (args[i] instanceof String) {
                Set<String> available = parseOptions((String) args[i]);
                if (available == null) return;
                parsedLive = true;
                if (available.equals(pathfinderConfig.availableSpiritTrees)) return;
                pathfinderConfig.availableSpiritTrees = available;
                configManager.setRSProfileConfiguration(configGroup, CONFIG_KEY_SPIRIT_TREES,
                    available.isEmpty() ? CONFIRMED_NONE : String.join(",", planted()));
                onSynced.run();
                return;
            }
        }
    }

    /** Unplanted patches are present but grey. A partial menu cannot replace a good snapshot. */
    private static Set<String> parseOptions(String options) {
        Set<String> seen = new HashSet<>();
        Set<String> available = new HashSet<>();
        for (String row : options.split("\\|")) {
            String name = Text.removeTags(row).trim();
            if (!PathfinderConfig.FARMABLE_SPIRIT_TREES.contains(name)) continue;
            if (!seen.add(name)) return null;
            if (!row.contains(DISABLED_COLOUR)) available.add(name);
        }
        return seen.size() == PathfinderConfig.FARMABLE_SPIRIT_TREES.size() ? available : null;
    }

    /** Restore old whole-menu snapshots as well as the current patch-only format. */
    void restore() {
        if (isSynced()) return;
        String raw = configManager.getRSProfileConfiguration(configGroup, CONFIG_KEY_SPIRIT_TREES);
        if (raw == null || raw.isEmpty()) return;
        Set<String> names = new HashSet<>(Arrays.asList(raw.split(",")));
        boolean validEmpty = CONFIRMED_NONE.equals(raw) || names.contains("Tree Gnome Village");
        names.retainAll(PathfinderConfig.FARMABLE_SPIRIT_TREES);
        if (validEmpty || !names.isEmpty()) pathfinderConfig.availableSpiritTrees = names;
    }

    void reset() {
        pathfinderConfig.availableSpiritTrees = null;
        parsedLive = false;
    }
}
