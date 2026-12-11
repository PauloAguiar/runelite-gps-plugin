package gps;

import gps.pathfinder.*;
import java.util.Arrays;
import java.util.StringJoiner;
import java.util.function.*;
import lombok.RequiredArgsConstructor;
import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.config.*;

/**
 * What the client knows about the bank this session, and the cross-session snapshot (plan step
 * L16, out of the plugin class). The bank container is only populated once the bank has been
 * opened; until then "+ Bank" routes and the catalog's in-bank availability fall back to the
 * previous session's snapshot, persisted per character (RSProfile-scoped) when the setting is
 * on, and replaced by the live contents the first time the bank opens.
 */
@RequiredArgsConstructor final class BankSnapshotService {
    /** RSProfile-scoped (per character, per world type): {@code id:quantity} pairs. */
    static final String CONFIG_KEY_BANK_SNAPSHOT = "bankSnapshot";

    private final ConfigManager configManager;
    private final String configGroup;
    private final BooleanSupplier rememberBank;
    private final PathfinderConfig pathfinderConfig;

    private enum Source { WAITING_FOR_PROFILE, UNKNOWN, SAVED, LIVE }
    private volatile Source source = Source.WAITING_FOR_PROFILE;
    // The RS profile key captured while the bank was seen, so the save still lands in the right
    // profile if it happens after logout (when the current profile is no longer available).
    private String saveProfileKey;
    private boolean seenThisVisit;

    boolean needsOpenRead() { return !seenThisVisit; }

    boolean isKnown() { return source == Source.LIVE || isRestored(); }

    boolean needsSync() { return source == Source.UNKNOWN; }

    boolean isRestored() { return source == Source.SAVED; }

    static boolean isOpen(Client client) {
        var bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
        var pin = client.getWidget(InterfaceID.BankpinKeypad.UNIVERSE);
        return bank != null && !bank.isHidden() && (pin == null || pin.isHidden());
    }

    /** A full bank confirms its contents. Outside the bank the client may retain only some slots. */
    boolean bankOpened(ItemContainer bank, boolean interfaceOpen) {
        if (bank == null) return false;
        Item[] items = bank.getItems();
        if (items == null) return false;
        if (!interfaceOpen) {
            // Allow cached items as a fallback until a full bank or a saved snapshot is available.
            // An empty or partial update after close must never replace a complete copy.
            if (!isKnown() && items.length > 0 && pathfinderConfig.getBankSnapshot() == null)
                pathfinderConfig.setBankSnapshot(items);
            return false;
        }
        // Keep a copy, since the client can mutate the same container after the bank closes.
        boolean refresh = source != Source.LIVE ||
            (!seenThisVisit && !Arrays.equals(pathfinderConfig.getBankSnapshot(), items));
        pathfinderConfig.setBankSnapshot(items);
        seenThisVisit = true;
        source = Source.LIVE;
        if (rememberBank.getAsBoolean()) saveProfileKey = configManager.getRSProfileKey();
        return refresh;
    }

    /**
     * Writes the staged snapshot to RSProfile-scoped config so a later session can start with
     * it. One write per bank session: bank close, logout, plugin shutdown.
     */
    void persist() {
        if (saveProfileKey == null) return;
        String encoded = encode(pathfinderConfig.getBankSnapshot());
        if (encoded != null) configManager.setConfiguration(configGroup, saveProfileKey, CONFIG_KEY_BANK_SNAPSHOT, encoded);
        saveProfileKey = null;
    }

    /**
     * Loads the previous session's snapshot for the current character, if one was saved and the
     * bank has not been seen live. Login and plugin start.
     */
    void restore() {
        if (isKnown() || configManager.getRSProfileKey() == null) return;
        Item[] items = rememberBank.getAsBoolean()
            ? decode(configManager.getRSProfileConfiguration(configGroup, CONFIG_KEY_BANK_SNAPSHOT)) : null;
        if (items != null) pathfinderConfig.setBankSnapshot(items);
        source = items == null ? Source.UNKNOWN : Source.SAVED;
    }

    void bankClosed() {
        seenThisVisit = false;
        persist();
    }

    /** Logout: save the staged snapshot, then forget so the next character does not inherit it. */
    void forget() {
        bankClosed();
        source = Source.WAITING_FOR_PROFILE;
        pathfinderConfig.clearBank();
    }

    /** The setting turned on with the bank already seen live: save right away. */
    void rememberNow(boolean loggedIn) {
        if (source == Source.LIVE && loggedIn) {
            saveProfileKey = configManager.getRSProfileKey();
            persist();
        }
    }

    /**
     * The setting turned off: drop the stored snapshot. True when this session's knowledge came
     * from it (dropped as well, so the caller regenerates).
     */
    boolean forgetStored() {
        configManager.unsetRSProfileConfiguration(configGroup, CONFIG_KEY_BANK_SNAPSHOT);
        saveProfileKey = null;
        if (!isRestored()) return false;
        source = Source.UNKNOWN;
        pathfinderConfig.clearBank();
        return true;
    }

    /**
     * Serializes bank items as {@code id:quantity} pairs joined by commas. Empty slots and
     * placeholders (quantity 0) are dropped. A confirmed empty bank gets its own marker.
     */
    static String encode(Item[] items) {
        if (items == null) return null;
        var pairs = new StringJoiner(",").setEmptyValue("empty");
        for (var item : items)
            if (item != null && item.getId() >= 0 && item.getQuantity() > 0) pairs.add(item.getId() + ":" + item.getQuantity());
        return pairs.toString();
    }

    /** Parses {@link #encode}'s format back into items. Null on missing or malformed data. */
    static Item[] decode(String encoded) {
        if (encoded == null || encoded.isEmpty()) return null;
        if ("empty".equals(encoded)) return new Item[0];
        String[] pairs = encoded.split(",", -1);
        var items = new Item[pairs.length];
        try {
            for (int i = 0; i < pairs.length; i++) {
                int sep = pairs[i].indexOf(':');
                if (sep <= 0) return null;
                int id = Integer.parseInt(pairs[i].substring(0, sep)), quantity = Integer.parseInt(pairs[i].substring(sep + 1));
                if (id < 0 || quantity <= 0) return null;
                items[i] = new Item(id, quantity);
            }
        }
        catch (NumberFormatException e) {
            return null;
        }
        return items;
    }
}
