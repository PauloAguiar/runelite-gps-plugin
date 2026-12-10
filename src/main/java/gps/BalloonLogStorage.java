package gps;

import java.util.*;
import java.util.regex.*;
import net.runelite.api.*;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.config.*;

/**
 * Parses the balloon log-storage chat messages into per-type stored counts. The storage crates'
 * contents are not exposed through varbits or varps — the game only reveals them in chat (verified
 * against the dedicated tictac7x-balloon hub plugin, which uses the same approach; the message
 * patterns below follow its battle-tested set). Counts persist in the plugin config, so they
 * survive sessions; they start at 0 (conservative: no flight is assumed payable from storage until
 * the game has confirmed logs are there) and re-sync whenever the player stores logs, checks the
 * crate, or flies.
 */
public final class BalloonLogStorage {
    /** Config keys per log type, in {logs, oak, willow, yew, magic} order. */
    public static final String[] CONFIG_KEYS = {
        "balloonStoredLogs", "balloonStoredOakLogs", "balloonStoredWillowLogs",
        "balloonStoredYewLogs", "balloonStoredMagicLogs"};

    /** Display names per log type, in the same order as {@link #CONFIG_KEYS}. */
    public static final String[] TYPE_NAMES = {"normal", "oak", "willow", "yew", "magic"};

    /** Item ids per log type (for icons and requirement checks), in {@link #CONFIG_KEYS} order. */
    public static final int[] ITEM_IDS = {
        ItemID.LOGS, ItemID.OAK_LOGS, ItemID.WILLOW_LOGS, ItemID.YEW_LOGS, ItemID.MAGIC_LOGS};

    private static final Pattern LEFT = Pattern.compile("You have (?:(?<count>\\d+) sets|one set) of (?<type>.*) left in storage\\.");
    private static final Pattern USED_LAST = Pattern.compile("You used the last of your (?<type>.*)\\.");
    private static final Pattern STORED = Pattern.compile("You put the (?<type>.*) in the crate\\. You now have (?<count>\\d+) stored\\.");
    private static final Pattern NEEDED = Pattern.compile("You need 1 (?<type>.*) logs to make this trip\\.");
    private static final Pattern[] CHANGES = {STORED, LEFT, USED_LAST, NEEDED};
    private static final Pattern CHECK = Pattern.compile(
        "This crate currently contains (\\d+) logs, (\\d+) oak logs, (\\d+) willow logs, "
            + "(\\d+) yew logs and (\\d+) magic logs\\.");

    /**
     * The stored-count updates a chat message implies: config key -> new count. Empty when the
     * message is not a balloon-storage message.
     */
    public static Map<String, Integer> parse(String message) {
        Map<String, Integer> updates = new LinkedHashMap<>();
        Matcher check = CHECK.matcher(message);
        if (check.find()) {
            for (int i = 0; i < CONFIG_KEYS.length; i++)
                updates.put(CONFIG_KEYS[i], Integer.parseInt(check.group(i + 1)));
            return updates;
        }
        for (Pattern change : CHANGES) {
            Matcher match = change.matcher(message);
            if (!match.find()) continue;
            String key = keyOf(match.group("type"));
            if (key != null) {
                String count = change == STORED || change == LEFT ? match.group("count") : "0";
                updates.put(key, count == null ? 1 : Integer.parseInt(count));
            }
            break;
        }
        return updates;
    }

    /**
     * The log types worth warning about: below the threshold in storage AND belonging to a balloon
     * route the player has unlocked (a locked route's empty storage is noise, not a warning).
     * Arrays follow the {@link #TYPE_NAMES} order; returns display names.
     */
    /**
     * Tracks the storage from a chat line (plan step L34, out of the plugin class): the crates'
     * contents have no varbit, chat is the game's only client-side signal (the approach the
     * dedicated tictac7x-balloon plugin uses). Counts persist in config and let balloon flights be
     * paid from storage; the first count also marks the storage synced. Only with smart mode on,
     * and only the game (spam) and dialog (mesbox) channels carry these lines.
     */
    public static void track(ChatMessageType type, String message, ShortestPathConfig config,
        ConfigManager configManager, String configGroup) {
        if (!config.balloonSmartMode() || (type != ChatMessageType.SPAM && type != ChatMessageType.MESBOX)) return;
        Map<String, Integer> updates = parse(message);
        for (var update : updates.entrySet())
            configManager.setConfiguration(configGroup, update.getKey(), update.getValue());
        if (!updates.isEmpty() && !config.balloonStorageSynced())
            configManager.setConfiguration(configGroup, "balloonStorageSynced", true);
    }

    public static List<String> lowTypes(int[] stored, boolean[] unlocked, int threshold) {
        List<String> low = new ArrayList<>();
        for (int i = 0; i < TYPE_NAMES.length; i++) {
            if (unlocked[i] && stored[i] < threshold) low.add(TYPE_NAMES[i]);
        }
        return low;
    }

    /** The chat-parsed stored log counts, in {@link #TYPE_NAMES} order. */
    public static int[] counts(ShortestPathConfig config) {
        return new int[]{config.balloonStoredLogs(), config.balloonStoredOakLogs(),
            config.balloonStoredWillowLogs(), config.balloonStoredYewLogs(), config.balloonStoredMagicLogs()};
    }

    private static String keyOf(String type) {
        if (type.equals("Logs") || type.equals("regular")) return CONFIG_KEYS[0];
        for (int i = 0; i < TYPE_NAMES.length; i++) {
            String name = TYPE_NAMES[i];
            if (name.equals(type) || (i > 0 && type.equals(Character.toUpperCase(name.charAt(0)) + name.substring(1) + " logs")))
                return CONFIG_KEYS[i];
        }
        return null;
    }
}
