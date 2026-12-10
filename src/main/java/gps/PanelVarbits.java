package gps;

import java.util.*;
import net.runelite.api.*;

/**
 * The varbits the side panel shows (plan step L25, out of the plugin class), cached on the
 * client thread each game tick because the panel reads them on the Swing thread: the house
 * location and the balloon route unlocks.
 */
final class PanelVarbits {
    // Varbit 2187 (POH_HOUSE_LOCATION): 0 = no house; the cache's house-location enum 252 keys
    // the names by this value: 1-6 in release order, then Hosidius 8, Prifddinas 9 and Aldarin
    // 13, with no 7 or 10-12 (a Prifddinas owner once read as Aldarin from a guessed order).
    private static final int HOUSE_LOCATION = 2187;
    private static final String[] HOUSE_LOCATIONS = {
        null, "Rimmington", "Taverley", "Pollnivneach", "Rellekka", "Brimhaven", "Yanille",
        null, "Hosidius", "Prifddinas", null, null, null, "Aldarin"};
    // ZEP_MULTI_* in {Entrana, Taverley, Castle Wars, Grand Tree, Crafting Guild, Varrock} order.
    private static final int[] BALLOON_UNLOCKS = {2867, 2868, 2869, 2870, 2871, 2872};

    private volatile int houseLocationId;
    private volatile int[] balloonUnlockVarbits = new int[BALLOON_UNLOCKS.length];

    /** Client thread, once per game tick. */
    boolean onTick(Client client) {
        int location = client.getVarbitValue(HOUSE_LOCATION);
        boolean changed = location != houseLocationId;
        houseLocationId = location;
        var unlocks = new int[BALLOON_UNLOCKS.length];
        for (int i = 0; i < unlocks.length; i++) unlocks[i] = client.getVarbitValue(BALLOON_UNLOCKS[i]);
        changed |= !Arrays.equals(unlocks, balloonUnlockVarbits);
        balloonUnlockVarbits = unlocks;
        return changed;
    }

    /** The owned house's location name, or null without a house. */
    String houseLocationName() { return houseLocationName(houseLocationId); }

    static String houseLocationName(int id) {
        return (id > 0 && id < HOUSE_LOCATIONS.length) ? HOUSE_LOCATIONS[id] : null;
    }

    String balloonWarning(ShortestPathConfig config, boolean visited, int[] counts) {
        int threshold = config.balloonLogWarningThreshold();
        if (!visited || !config.useHotAirBalloons() || !config.balloonSmartMode() || threshold <= 0) return null;
        boolean[] unlocked = balloonRoutesUnlocked(balloonUnlockVarbits);
        boolean unknown = false;
        for (int i = 0; i < unlocked.length; i++) {
            if (!unlocked[i]) continue;
            if (counts[i] < 0) unknown = true;
            else if (counts[i] < threshold) return BalloonLogStorage.empty(counts) ? "no logs" : "low logs";
        }
        return unknown ? "check logs" : null;
    }

    /**
     * Which balloon log types have an unlocked route, in {@link BalloonLogStorage#TYPE_NAMES}
     * order: normal logs (Entrana or Taverley) unlock at quest completion (2), the rest on the
     * first flight (1).
     */
    static boolean[] balloonRoutesUnlocked(int[] unlocks) {
        return new boolean[]{
            unlocks[0] >= 2 || unlocks[1] >= 2, unlocks[4] >= 1, unlocks[5] >= 1, unlocks[2] >= 1, unlocks[3] >= 1};
    }
}
