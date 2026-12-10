package gps;

import com.google.gson.*;
import gps.transport.*;
import java.util.*;
import java.util.function.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.*;

/**
 * The persisted user choices (plan step L15, out of the plugin class): the excluded methods, the
 * routes mode, the search history and the favourite destinations, each as one config value.
 * The plugin owns the live copies; this is where they are read at startup and written on change.
 */
@Slf4j @RequiredArgsConstructor final class ChoiceStore {
    static final String CONFIG_KEY_EXCLUSIONS = "alternativeRoutesExclusions";
    static final String CONFIG_KEY_MODE = "alternativeRoutesMode";
    static final String CONFIG_KEY_BANK_MODE = "previousBankRoutesMode";
    // The search box's recent selections (most recent first).
    static final String CONFIG_KEY_SEARCH_HISTORY = "searchHistory";
    static final String CONFIG_KEY_FAVORITES = "favoriteDestinations";
    static final int FAVORITES_LIMIT = 100;

    // Suppliers: the plugin's injected services arrive after its fields initialise.
    private final Supplier<ConfigManager> configManager;
    private final Supplier<Gson> gson;
    private final String configGroup;

    private String get(String key) { return configManager.get().getConfiguration(configGroup, key); }

    private void put(String key, String value) { configManager.get().setConfiguration(configGroup, key, value); }

    void saveSeconds(String key, int value) { configManager.get().setConfiguration(configGroup, key, value); }

    int seconds(String key) {
        return Objects.requireNonNullElse(configManager.get().getConfiguration(configGroup, key, Integer.class), 0);
    }

    void saveJson(String key, Object value) {
        try {
            put(key, gson.get().toJson(value));
        }
        catch (Exception e) {
            log.warn("Failed to save {}", key, e);
        }
    }

    <T> List<T> loadList(String key, Class<T[]> type) {
        try {
            T[] saved = gson.get().fromJson(get(key), type);
            if (saved != null) return Arrays.asList(saved);
        }
        catch (Exception e) {
            log.warn("Failed to load {}", key, e);
        }
        return List.of();
    }

    void saveExclusions(Set<TeleportMethod> exclusions) { saveJson(CONFIG_KEY_EXCLUSIONS, exclusions); }

    /**
     * The persisted exclusion set. Entries without a type are dropped, and so are seasonal
     * methods: they used to be seeded here as the "disabled by default" mechanism and are gated by
     * the "Enable seasonal transports" toggle now, so any a prior version persisted would linger
     * in the set (and in debug captures) forever. The cleaned set is written back once.
     */
    Set<TeleportMethod> loadExclusions() {
        Set<TeleportMethod> exclusions = new HashSet<>();
        boolean dropped = false;
        for (var method : loadList(CONFIG_KEY_EXCLUSIONS, TeleportMethod[].class)) {
            if (method == null || method.getType() == null || method.getType() == TransportType.SEASONAL_TRANSPORTS)
                dropped = true;
            else exclusions.add(method);
        }
        if (dropped) saveExclusions(exclusions);
        return exclusions;
    }

    void saveRoutesMode(AlternativeRoutesMode mode) {
        put(CONFIG_KEY_MODE, mode.name());
    }

    void saveBankMode(AlternativeRoutesMode mode) {
        put(CONFIG_KEY_BANK_MODE, mode.name());
    }

    AlternativeRoutesMode loadBankMode() {
        return decodeRoutesMode(get(CONFIG_KEY_BANK_MODE));
    }

    /** The persisted routes mode, or null when none was saved (the plugin keeps its default). */
    AlternativeRoutesMode loadRoutesMode() {
        return decodeRoutesMode(get(CONFIG_KEY_MODE));
    }

    /** A mode by name, the legacy 3-mode names mapped onto the Owned/All split, else null. */
    static AlternativeRoutesMode decodeRoutesMode(String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            return AlternativeRoutesMode.valueOf(value);
        }
        catch (IllegalArgumentException e) {
            switch (value) {
                case "AVAILABLE":
                    return AlternativeRoutesMode.OWNED_INVENTORY;
                case "AVAILABLE_WITH_BANK":
                    return AlternativeRoutesMode.OWNED_WITH_BANK;
                case "ALL_TELEPORTS":
                case "ALL_UNLOCKED":
                    // The unlocked-only middle mode was folded into All.
                    return AlternativeRoutesMode.ALL_EVERYTHING;
                default:
                    log.warn("Unknown alternative-routes mode '{}'", value);
                    return null;
            }
        }
    }

    void saveSearchHistory(List<Destinations.Entry> history) {
        put(CONFIG_KEY_SEARCH_HISTORY, SearchHistory.serialize(history));
    }

    List<Destinations.Entry> loadSearchHistory() {
        return SearchHistory.deserialize(get(CONFIG_KEY_SEARCH_HISTORY));
    }

    void saveFavorites(List<Destinations.Entry> favorites) {
        put(CONFIG_KEY_FAVORITES, SearchHistory.serialize(favorites));
    }

    List<Destinations.Entry> loadFavorites() {
        return SearchHistory.deserialize(get(CONFIG_KEY_FAVORITES), FAVORITES_LIMIT);
    }
}
