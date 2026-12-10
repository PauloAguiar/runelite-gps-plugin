package gps.transport;

import static gps.ConfigOverrides.override;
import java.util.*;

import lombok.Getter;
import gps.*;
import static gps.transport.TransportType.*;

/**
 * Manages the enabled/disabled state and cost thresholds of each TransportType
 * based on config.
 * This centralizes the config reading logic and automatically wires config
 * methods
 * from TransportType to ShortestPathConfig.
 *
 * <p>
 * When adding a new TransportType with config options, you only need to:
 * <ol>
 * <li>Add the config methods to ShortestPathConfig</li>
 * <li>Add the enum entry to TransportType with method references for the
 * enabledGetter and costGetter</li>
 * </ol>
 * This class will automatically pick up the new config getters.
 *
 * <p>
 * <b>Special cases:</b>
 * <ul>
 * <li>{@link TransportType#TELEPORTATION_ITEM} and
 * {@link TransportType#TELEPORTATION_BOX}
 * have no enabledGetter because they are controlled by the
 * {@link TeleportationItem} enum
 * via {@code useTeleportationItems} config. The per-transport filtering is
 * handled
 * in {@link TeleportationItem#allows(boolean)}.</li>
 * <li>{@link TransportType#TRANSPORT} has no enabledGetter because it's the
 * base transport
 * type and is always enabled.</li>
 * </ul>
 */
public class TransportTypeConfig {
    private final EnumSet<TransportType> disabled = EnumSet.noneOf(TransportType.class);
    /**
     * The toggles as configured, before {@link #disableUnless}/{@link #setEnabled} adjust the
     * effective states. Snapshotted once per {@link #refresh()} (plan step N5): the catalog
     * classification asked the live config for every one of ~14,000 rows, and each read is a
     * ConfigManager lookup in the client.
     */
    private final EnumSet<TransportType> configDisabled = EnumSet.noneOf(TransportType.class);
    private final Map<TransportType, Integer> costThresholds = new EnumMap<>(TransportType.class);
    private final ShortestPathConfig config;
    @Getter private TeleportationItem teleportationItemSetting;

    public TransportTypeConfig(ShortestPathConfig config) {
        this.config = config;
        refresh();
    }

    /**
     * A copy carrying {@code source}'s state as refreshed and adjusted so far, without re-reading
     * the live config (plan step N8: a parallel-search sibling must see exactly the type states
     * its source's refresh produced, runtime adjustments included, and is built off the client
     * thread).
     */
    public TransportTypeConfig(TransportTypeConfig source) {
        this.config = source.config;
        this.teleportationItemSetting = source.teleportationItemSetting;
        disabled.addAll(source.disabled);
        configDisabled.addAll(source.configDisabled);
        this.costThresholds.putAll(source.costThresholds);
    }

    /**
     * Refreshes all transport type enabled states and cost thresholds from config.
     * Uses the functional getters defined in TransportType to read config values.
     */
    public void refresh() {
        // Cache the teleportation item setting
        teleportationItemSetting = override("useTeleportationItems", config.useTeleportationItems());

        configDisabled.clear();
        for (var type : TransportType.values()) {
            if (type != TELEPORTATION_ITEM && type != TELEPORTATION_BOX
                && !override(type, !type.hasEnabledGetter() || type.getEnabledGetter().apply(config))) configDisabled.add(type);
            costThresholds.put(type, type.hasCostGetter() ? override(type, type.getCostGetter().apply(config)) : 0);
        }
        disabled.clear();
        disabled.addAll(configDisabled);
        setTeleportationItemSetting(teleportationItemSetting);
    }

    /**
     * Checks if a transport type is enabled in config.
     */
    public boolean isEnabled(TransportType type) { return !disabled.contains(type); }

    /**
     * Gets the cost threshold for a transport type.
     */
    public int getCost(TransportType type) { return costThresholds.getOrDefault(type, 0); }

    /**
     * Overrides the teleportation-item setting (used by the alternative-routes planning copy to force a
     * mode independent of the user's config). Keeps the teleport-item/box enabled states consistent.
     */
    public void setTeleportationItemSetting(TeleportationItem setting) {
        this.teleportationItemSetting = setting;
        for (var type : List.of(TELEPORTATION_ITEM, TELEPORTATION_BOX)) {
            boolean enabled = setting != TeleportationItem.NONE;
            setEnabled(type, enabled);
            if (enabled) configDisabled.remove(type);
            else configDisabled.add(type);
        }
    }

    /**
     * Sets the enabled state for a transport type.
     * Used for runtime modifications (e.g., disabling fairy rings without dramen
     * staff).
     */
    public void setEnabled(TransportType type, boolean enabled) {
        if (enabled) disabled.remove(type);
        else disabled.add(type);
    }

    /**
     * Disables a transport type unless a condition is met.
     * If the condition is false, the type is disabled.
     * If the condition is true, the current enabled state is preserved (not
     * changed).
     * Useful for quest/item requirements that can only restrict, not enable.
     */
    /**
     * The user's checkbox alone: the raw config value for this type, WITHOUT the quest-progress
     * {@link #disableUnless} overlay. The catalog's "switched off in Travel options" lock reason
     * must not fire for a type that is merely quest-locked (that classifies MISSING_QUEST).
     */
    /** The toggle as configured at the last {@link #refresh()}, ignoring later runtime adjustments. */
    public boolean isEnabledInConfig(TransportType type) { return !configDisabled.contains(type); }

    public void disableUnless(TransportType type, boolean condition) {
        if (!condition) disabled.add(type);
    }
}
